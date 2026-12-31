package dev.hollows.patterns.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

/**
 * The waypoints of the current lobby, plus those of lobbies visited in the last 24 hours. Once added, a waypoint stays
 * until the player removes it or leaves; chunks unloading does not matter. Client thread only.
 */
public final class MarkerBook {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    static final long KEEP_MILLIS = 24L * 60 * 60 * 1000;

    public enum Outcome {
        ADDED,
        /** Already marked, but more of the structure is visible now. */
        GROWN,
        KNOWN, REMOVED_BY_PLAYER, FULL
    }

    private static final class Lobby {
        long savedAt;
        List<Marker> markers = new ArrayList<>();
        /** Spots the player deleted; the scanner must not bring them back by itself. */
        List<Marker> removed = new ArrayList<>();
    }

    private static final class SaveFile {
        int version = 1;
        Map<String, Lobby> lobbies = new HashMap<>();
    }

    private final LongSupplier clock;
    private SaveFile saved = new SaveFile();
    private Lobby current = new Lobby();
    private String lobbyId;
    private boolean unsaved;

    public MarkerBook(LongSupplier clock) {
        this.clock = clock;
    }

    /** Reads saved lobbies. Unusable entries are dropped. @return false if the text is not a save file at all */
    public boolean load(String json) {
        SaveFile file;
        try {
            file = GSON.fromJson(json, SaveFile.class);
        } catch (JsonParseException | StackOverflowError e) {
            return false;
        }
        if (file == null || file.lobbies == null) {
            return false;
        }
        long cutoff = clock.getAsLong() - KEEP_MILLIS;
        file.lobbies.values().removeIf(lobby -> lobby == null || lobby.savedAt < cutoff || lobby.markers == null || lobby.removed == null);
        file.lobbies.values().forEach(lobby -> {
            lobby.markers.removeIf(marker -> marker == null || !marker.isUsable());
            lobby.removed.removeIf(marker -> marker == null || !marker.isUsable());
        });
        saved = file;
        return true;
    }

    /** The text to write to disk, if anything changed since the last call. */
    public Optional<String> takeUnsaved() {
        if (!unsaved) {
            return Optional.empty();
        }
        unsaved = false;
        return Optional.of(GSON.toJson(saved));
    }

    public List<Marker> all() {
        return List.copyOf(current.markers);
    }

    /**
     * The waypoints of some patterns. If several structures of one target were found in the same place, only the largest
     * find is shown; the others are kept for when that one is switched off.
     */
    public List<Marker> of(Set<String> patterns) {
        List<Marker> shown = new ArrayList<>();
        for (Marker marker : current.markers) {
            if (!patterns.contains(marker.pattern())) {
                continue;
            }
            if (shown.stream().noneMatch(other -> other.sameStructure(marker) && other.blocks() >= marker.blocks())) {
                shown.removeIf(marker::sameStructure);
                shown.add(marker);
            }
        }
        return List.copyOf(shown);
    }

    /** Null until the scoreboard has shown an id. */
    public String lobbyId() {
        return lobbyId;
    }

    /** Leaving the world: nothing is shown any more. Saved lobbies stay for 24 hours. */
    public void leave() {
        current = new Lobby();
        lobbyId = null;
    }

    /** Waypoints found before the id was known move into the lobby. Changing straight to another id starts clean. */
    public void enter(String id) {
        if (id.equals(lobbyId)) {
            return;
        }
        Lobby early = lobbyId == null ? current : new Lobby();
        lobbyId = id;
        current = saved.lobbies.getOrDefault(id, new Lobby());
        current.removed.addAll(early.removed);
        for (Marker marker : early.markers) {
            if (current.markers.stream().noneMatch(marker::sameFind) && current.removed.stream().noneMatch(marker::sameStructure)) {
                current.markers.add(marker);
            }
        }
        touch();
    }

    public Outcome offer(Match match, int maxPerPattern) {
        Marker marker = Marker.of(match);
        for (int i = 0; i < current.markers.size(); i++) {
            Marker old = current.markers.get(i);
            if (old.sameFind(marker)) {
                if (marker.blocks() <= old.blocks()) {
                    if (!marker.order().equals(old.order()) && (old.order().isEmpty() || marker.box().equals(old.box()))) {
                        current.markers.set(i, old.withOrder(marker.order()));
                        touch();
                    }
                    return Outcome.KNOWN;
                }
                // It may now join finds that were separate while a chunk between them was missing.
                current.markers.removeIf(marker::sameFind);
                current.markers.add(Math.min(i, current.markers.size()), marker);
                touch();
                return Outcome.GROWN;
            }
        }
        if (current.removed.stream().anyMatch(marker::sameStructure)) {
            return Outcome.REMOVED_BY_PLAYER;
        }
        if (current.markers.stream().filter(old -> old.pattern().equals(marker.pattern())).count() >= maxPerPattern) {
            return Outcome.FULL;
        }
        current.markers.add(marker);
        touch();
        return Outcome.ADDED;
    }

    /** Removes a waypoint and keeps the scanner from adding it again; see {@link #forgetRemoved}. */
    public void remove(Marker marker) {
        List<Marker> same = current.markers.stream().filter(marker::sameStructure).toList();
        current.markers.removeAll(same);
        current.removed.addAll(same);
        touch();
    }

    public int clear() {
        int count = current.markers.size();
        current.removed.addAll(current.markers);
        current.markers.clear();
        touch();
        return count;
    }

    /** Lets removed spots be found again. */
    public void forgetRemoved() {
        current.removed.clear();
        touch();
    }

    /** The pattern is gone or its rules changed, so its old waypoints mean nothing any more. */
    public void dropPattern(String name) {
        Predicate<Marker> ofPattern = marker -> marker.pattern().equals(name);
        current.markers.removeIf(ofPattern);
        current.removed.removeIf(ofPattern);
        touch();
    }

    /** Applies a new name, label or colour to existing waypoints. */
    public void restyle(String oldName, PatternDef pattern) {
        current.markers.replaceAll(marker -> restyled(marker, oldName, pattern));
        current.removed.replaceAll(marker -> restyled(marker, oldName, pattern));
        touch();
    }

    private static Marker restyled(Marker marker, String oldName, PatternDef pattern) {
        return marker.pattern().equals(oldName)
                ? new Marker(pattern.fullName(), pattern.target(), pattern.label(), pattern.color(), marker.box(), marker.blocks(), marker.order(),
                        marker.reach()) : marker;
    }

    private void touch() {
        if (lobbyId != null) {
            current.savedAt = clock.getAsLong();
            saved.lobbies.put(lobbyId, current);
            unsaved = true;
        }
    }
}
