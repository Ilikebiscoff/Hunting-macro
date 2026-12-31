package dev.hollows.debugdump.util;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/** Turns per-tick entity snapshots into appear/remove rows. Pure: it is fed samples and returns CSV rows. */
public final class TrackLog {
    public static final String CSV_HEADER = TextUtil.csvRow("event", "tick", "id", "uuid", "type", "name", "label_stands",
            "first_tick", "first_dist_3d", "first_dist_horizontal", "last_tick", "last_dist_3d", "last_dist_horizontal",
            "removal_dist_3d", "removal_dist_horizontal", "max_dist_3d", "max_dist_horizontal",
            "last_x", "last_y", "last_z", "moved_since_first", "last_health");

    /** A new entity's name metadata may arrive after the entity, so the last non-blank value is kept. */
    public record Sample(int id, UUID uuid, String type, String name, String labels,
                         double x, double y, double z, Float health) {
    }

    public record Viewer(double x, double y, double z) {
        double distance(Sample s) {
            return Math.sqrt(square(s.x - x) + square(s.y - y) + square(s.z - z));
        }

        double horizontal(Sample s) {
            return Math.hypot(s.x - x, s.z - z);
        }
    }

    private record Key(int id, UUID uuid) {
    }

    private static final class Tracked {
        final long firstTick;
        final Sample first;
        final double firstDistance;
        final double firstHorizontal;
        long lastTick;
        Sample last;
        String name = "";
        String labels = "";
        double lastDistance;
        double lastHorizontal;
        double maxDistance;
        double maxHorizontal;

        Tracked(long tick, Sample sample, Viewer viewer) {
            firstTick = tick;
            first = sample;
            firstDistance = viewer.distance(sample);
            firstHorizontal = viewer.horizontal(sample);
            update(tick, sample, viewer);
        }

        void update(long tick, Sample sample, Viewer viewer) {
            lastTick = tick;
            last = sample;
            name = sample.name.isBlank() ? name : sample.name;
            labels = sample.labels.isBlank() ? labels : sample.labels;
            lastDistance = viewer.distance(sample);
            lastHorizontal = viewer.horizontal(sample);
            maxDistance = Math.max(maxDistance, lastDistance);
            maxHorizontal = Math.max(maxHorizontal, lastHorizontal);
        }

        double moved() {
            return Math.sqrt(square(last.x - first.x) + square(last.y - first.y) + square(last.z - first.z));
        }
    }

    private static final class TypeStats {
        final List<Double> removals = new ArrayList<>();
        final List<Double> appearances = new ArrayList<>();
    }

    private final Map<Key, Tracked> tracked = new LinkedHashMap<>();
    private final Map<String, TypeStats> stats = new TreeMap<>();
    private boolean started;
    private int appeared;
    private int removed;

    public List<String> tick(long tick, Viewer viewer, List<Sample> samples) {
        List<String> rows = new ArrayList<>();
        Set<Key> present = new HashSet<>();
        for (Sample sample : samples) {
            Key key = new Key(sample.id, sample.uuid);
            present.add(key);
            Tracked entry = tracked.get(key);
            if (entry != null) {
                entry.update(tick, sample, viewer);
                continue;
            }
            entry = new Tracked(tick, sample, viewer);
            tracked.put(key, entry);
            rows.add(row(started ? "APPEAR" : "PRESENT_AT_START", tick, entry, null));
            if (started) {
                appeared++;
                stats(sample.type).appearances.add(entry.firstHorizontal);
            }
        }
        tracked.entrySet().removeIf(e -> {
            if (present.contains(e.getKey())) {
                return false;
            }
            Tracked entry = e.getValue();
            boolean dead = entry.last.health != null && entry.last.health <= 0;
            rows.add(row(dead ? "REMOVE_DEAD" : "REMOVE", tick, entry, viewer));
            removed++;
            if (!dead) {
                stats(entry.last.type).removals.add(entry.lastHorizontal);
            }
            return true;
        });
        started = true;
        return rows;
    }

    /** Closes every open entry without counting it as a removal, e.g. STILL_LOADED or LEVEL_CHANGED. */
    public List<String> closeAll(String event, long tick) {
        List<String> rows = tracked.values().stream().map(entry -> row(event, tick, entry, null)).toList();
        tracked.clear();
        started = false;
        return rows;
    }

    public int appeared() {
        return appeared;
    }

    public int removed() {
        return removed;
    }

    /** Horizontal distance statistics per entity type, one line each. */
    public List<String> summary() {
        List<String> lines = new ArrayList<>();
        stats.forEach((type, s) -> lines.add(type
                + "\n    removed : " + describe(s.removals)
                + "\n    appeared: " + describe(s.appearances)));
        return lines;
    }

    private TypeStats stats(String type) {
        return stats.computeIfAbsent(type, t -> new TypeStats());
    }

    private static String describe(List<Double> values) {
        if (values.isEmpty()) {
            return "none";
        }
        List<Double> sorted = values.stream().sorted().toList();
        int half = sorted.size() / 2;
        double median = sorted.size() % 2 == 1 ? sorted.get(half) : (sorted.get(half - 1) + sorted.get(half)) / 2;
        return TextUtil.fmt("n=%d  min=%.2f  median=%.2f  max=%.2f", sorted.size(), sorted.getFirst(),
                median, sorted.getLast());
    }

    private static String row(String event, long tick, Tracked e, Viewer atRemoval) {
        Double removal3d = atRemoval == null ? null : (Double) atRemoval.distance(e.last);
        Double removalHorizontal = atRemoval == null ? null : (Double) atRemoval.horizontal(e.last);
        return TextUtil.csvRow(event, tick, e.last.id, e.last.uuid, e.last.type, e.name, e.labels,
                e.firstTick, e.firstDistance, e.firstHorizontal, e.lastTick, e.lastDistance, e.lastHorizontal,
                removal3d, removalHorizontal, e.maxDistance, e.maxHorizontal,
                e.last.x, e.last.y, e.last.z, e.moved(), e.last.health);
    }

    private static double square(double value) {
        return value * value;
    }
}
