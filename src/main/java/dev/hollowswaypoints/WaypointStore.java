package dev.hollowswaypoints;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class WaypointStore {
    private static final Logger LOG = LoggerFactory.getLogger("hollows-waypoints");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final double SAME_SPOT_BLOCKS = 48.0;
    private static final long KEEP_MILLIS = 86400000L;
    private final Path file;
    private final List<Waypoint> current = new ArrayList<>();
    private SaveFile saved = new SaveFile();
    private String lobbyId;

    WaypointStore(Path file) {
        this.file = file;
        SaveFile read = readJson(file, SaveFile.class);
        if (read != null && read.lobbies != null) {
            long cutoff = System.currentTimeMillis() - KEEP_MILLIS;
            read.lobbies.values().removeIf(l -> l == null || l.waypoints == null || l.savedAt < cutoff);
            read.lobbies.values().forEach(l -> l.waypoints.removeIf(w -> w == null || w.name() == null));
            saved = read;
        }
    }

    List<Waypoint> all() {
        return List.copyOf(current);
    }

    void leaveLobby() {
        current.clear();
        lobbyId = null;
    }

    void enterLobby(String id) {
        if (id.equals(lobbyId)) {
            return;
        }
        lobbyId = id;
        Lobby lobby = saved.lobbies.get(id);
        if (lobby != null) {
            for (Waypoint old : lobby.waypoints) {
                if (current.stream().noneMatch(w -> sameSpot(w, old))) {
                    current.add(old);
                }
            }
        }

        if (!current.isEmpty()) {
            save();
        }
    }

    boolean hasLobby() {
        return lobbyId != null;
    }

    boolean sighted(Waypoint seen) {
        for (int i = 0; i < current.size(); i++) {
            Waypoint old = current.get(i);
            if (!old.auto() || !sameSpot(old, seen)) {
                continue;
            }
            if (old.distanceSq(seen.x(), seen.y(), seen.z()) > 4.0) {
                current.set(i, seen);
                save();
            }

            return false;
        }

        add(seen);
        return true;
    }

    void add(Waypoint waypoint) {
        current.add(waypoint);
        save();
    }

    int remove(String name) {
        int before = current.size();
        current.removeIf(w -> w.name().equalsIgnoreCase(name));
        save();
        return before - current.size();
    }

    void remove(Waypoint waypoint) {
        if (current.remove(waypoint)) {
            save();
        }
    }

    void recolor(String name, int color) {
        current.replaceAll(w -> w.auto() && w.name().equals(name) ? new Waypoint(w.name(), w.x(), w.y(), w.z(), color, true) : w);
        save();
    }

    void clear() {
        current.clear();
        save();
    }

    private static boolean sameSpot(Waypoint a, Waypoint b) {
        return a.name().equals(b.name()) && a.distanceSq(b.x(), b.y(), b.z()) < SAME_SPOT_BLOCKS * SAME_SPOT_BLOCKS;
    }

    private void save() {
        if (lobbyId == null) {
            return;
        }
        Lobby lobby = new Lobby();
        lobby.savedAt = System.currentTimeMillis();
        lobby.waypoints.addAll(current);
        saved.lobbies.put(lobbyId, lobby);
        writeJson(file, saved);
    }

    static <T> T readJson(Path path, Class<T> type) {
        if (!Files.exists(path)) {
            return null;
        }
        try {
            return GSON.fromJson(Files.readString(path), type);
        } catch (IOException | RuntimeException e) {
            LOG.warn("Could not read {}, using defaults", path, e);
            return null;
        }
    }

    static void writeJson(Path path, Object value) {
        try {
            Files.createDirectories(path.getParent());
            Path temp = path.resolveSibling(path.getFileName() + ".tmp");
            Files.writeString(temp, GSON.toJson(value));
            Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            LOG.warn("Could not save {}", path, e);
        }
    }

    static final class Lobby {
        long savedAt;
        List<Waypoint> waypoints = new ArrayList<>();
    }

    static final class SaveFile {
        Map<String, Lobby> lobbies = new HashMap<>();
    }
}
