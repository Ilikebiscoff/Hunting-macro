package dev.hollowswaypoints;

import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

final class LobbyHunt {
    private static final long KEEP_MILLIS = 86400000L;
    private final Path file;
    private final LongSupplier clock;
    private SaveFile saved = new SaveFile();
    private Seen here = new Seen();
    private String lobbyId;
    private int guardians;
    private int corleones;
    private int alerts;
    private int recognised;

    LobbyHunt(Path file, LongSupplier clock) {
        this.file = file;
        this.clock = clock;
        SaveFile read = WaypointStore.readJson(file, SaveFile.class);
        if (read != null && read.lobbies != null) {
            saved = read;
            dropExpired();
        }
    }

    String enter(String id) {
        if (id.equals(lobbyId)) {
            return null;
        } else {
            dropExpired();
            Seen beforeId = here;
            Seen known = saved.lobbies.get(id);
            String line = null;
            if (known != null) {
                recognised++;
                line = "Seen this lobby before: Key Guardian x"
                    + known.guardians
                    + ", Corleone x"
                    + known.corleones
                    + " ("
                    + ago(clock.getAsLong() - known.lastVisited)
                    + ")";
            }

            here = known != null ? known : new Seen();
            if (beforeId.announced != null) {
                here.announced = beforeId.announced;
                here.announcedAt = beforeId.announcedAt;
            }

            lobbyId = id;
            save();
            return line;
        }
    }

    boolean update(int guardiansNow, int corleonesNow, int guardianGoal, int corleoneGoal) {
        guardians = guardiansNow;
        corleones = corleonesNow;
        boolean changed = guardians > here.guardians || corleones > here.corleones;
        here.guardians = Math.max(here.guardians, guardians);
        here.corleones = Math.max(here.corleones, corleones);
        String goal = guardianGoal + "/" + corleoneGoal;
        boolean announce = (guardianGoal > 0 || corleoneGoal > 0)
            && guardians >= guardianGoal
            && corleones >= corleoneGoal
            && (here.announced == null || !goal.equals(here.announced) && here.total() > here.announcedAt);
        if (announce) {
            here.announced = goal;
            here.announcedAt = here.total();
            alerts++;
        }

        if (changed || announce) {
            save();
        }

        return announce;
    }

    void leave() {
        save();
        here = new Seen();
        lobbyId = null;
        guardians = 0;
        corleones = 0;
    }

    List<Visit> recent() {
        dropExpired();
        return saved.lobbies.entrySet().stream()
            .map(e -> new Visit(e.getKey(), e.getValue().guardians, e.getValue().corleones, e.getValue().lastVisited, e.getKey().equals(lobbyId)))
            .sorted(Comparator.comparing(Visit::current).thenComparing(Visit::lastVisited).reversed())
            .toList();
    }

    void clearHistory() {
        saved.lobbies.clear();
        if (lobbyId == null) {
            WaypointStore.writeJson(file, saved);
        } else {
            save();
        }
    }

    String lobbyId() {
        return lobbyId;
    }

    int guardians() {
        return guardians;
    }

    int corleones() {
        return corleones;
    }

    int alerts() {
        return alerts;
    }

    int recognised() {
        return recognised;
    }

    static String ago(long millis) {
        long minutes = millis / 60000L;
        if (minutes < 1L) {
            return "just now";
        } else {
            return minutes < 60L ? minutes + " min ago" : minutes / 60L + " h ago";
        }
    }

    private void dropExpired() {
        long cutoff = clock.getAsLong() - KEEP_MILLIS;
        saved.lobbies.values().removeIf(s -> s == null || s.lastVisited < cutoff);
    }

    private void save() {
        if (lobbyId == null) {
            return;
        }
        here.lastVisited = clock.getAsLong();
        saved.lobbies.put(lobbyId, here);
        WaypointStore.writeJson(file, saved);
    }

    static final class SaveFile {
        Map<String, Seen> lobbies = new HashMap<>();
    }

    static final class Seen {
        long lastVisited;
        int guardians;
        int corleones;
        String announced;
        int announcedAt;

        int total() {
            return guardians + corleones;
        }
    }

    record Visit(String id, int guardians, int corleones, long lastVisited, boolean current) {
    }
}
