package dev.hollows.patterns.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.LongSupplier;

/** Every block id the player or a match has identified so far, and a snapshot of every match. Client thread only. */
public final class BlockLibrary {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final int VERSION = 1;
    static final int MAX_SNAPSHOTS = 500;

    public enum Source {
        LOOKING_AT("looking-at"), AROUND_ME("around-me"), TYPED("typed"), MIDDLE_CLICK("middle-click"), MATCH("match"), SHARED("shared");

        private final String id;

        Source(String id) {
            this.id = id;
        }
    }

    public enum Order {
        COUNT("count", Comparator.comparingInt(Entry::count).reversed()),
        NAME("name", Comparator.comparing(entry -> BlockIds.shorten(entry.block()))),
        LATEST("latest", Comparator.comparingLong(Entry::lastSeen).reversed()),
        FIRST("oldest", Comparator.comparingLong(Entry::firstSeen));

        private final String label;
        private final Comparator<Entry> comparator;

        Order(String label, Comparator<Entry> comparator) {
            this.label = label;
            this.comparator = comparator.thenComparing(Entry::block);
        }

        public String label() {
            return label;
        }

        public Order next() {
            return values()[(ordinal() + 1) % values().length];
        }
    }

    /**
     * @param firstSeen epoch milliseconds, like lastSeen
     * @param count     how many times the block was identified; always the sum of the source counts
     * @param sources   count by source id
     * @param patterns  patterns it was used for
     * @param areas     scoreboard areas it was identified in
     */
    public record Entry(String block, long firstSeen, long lastSeen, int count, Map<String, Integer> sources,
                        List<String> patterns, List<String> areas) {
        private Entry plus(long now, Source source, String pattern, String area) {
            Map<String, Integer> newSources = new TreeMap<>(sources);
            newSources.merge(source.id, 1, Integer::sum);
            return new Entry(block, firstSeen, Math.max(lastSeen, now), count + 1, newSources, with(patterns, pattern), with(areas, area));
        }

        private boolean isUsable() {
            return block != null && BlockIds.normalize(block).filter(block::equals).isPresent() && count > 0
                    && sources != null && patterns != null && areas != null && !hasNull(sources.values())
                    && !hasNull(patterns) && !hasNull(areas);
        }
    }

    /** @param lobby null if the scoreboard showed none */
    public record Snapshot(long time, String pattern, String area, String lobby, String center, Box box, int blocks,
                           Map<String, Integer> histogram) {
        private boolean isUsable() {
            return pattern != null && area != null && center != null && box != null && histogram != null
                    && !hasNull(histogram.values());
        }

        private boolean sameSpot(Snapshot other) {
            return pattern.equals(other.pattern) && Objects.equals(lobby, other.lobby) && box.intersects(other.box);
        }
    }

    private final LongSupplier clock;
    private final Map<String, Entry> entries = new LinkedHashMap<>();
    private final List<Snapshot> snapshots = new ArrayList<>();
    private boolean unsaved;

    public BlockLibrary(LongSupplier clock) {
        this.clock = clock;
    }

    /**
     * Replaces the content with a saved file. Never throws; unusable parts are dropped.
     *
     * @return what was wrong, empty if nothing
     */
    public List<String> load(String text) {
        entries.clear();
        snapshots.clear();
        List<String> problems = new ArrayList<>();
        JsonObject file;
        try {
            JsonElement root = JsonParser.parseString(text);
            if (!root.isJsonObject()) {
                return List.of("not a JSON object");
            }
            file = root.getAsJsonObject();
        } catch (JsonParseException | StackOverflowError e) {
            return List.of("not valid JSON");
        }
        for (Entry entry : list(file, "blocks", Entry.class, problems)) {
            if (entry.isUsable() && !entries.containsKey(entry.block())) {
                entries.put(entry.block(), entry);
            } else {
                problems.add("skipped a bad or repeated block entry");
            }
        }
        for (Snapshot snapshot : list(file, "matches", Snapshot.class, problems)) {
            if (snapshot.isUsable()) {
                snapshots.add(snapshot);
            } else {
                problems.add("skipped a bad match entry");
            }
        }
        return List.copyOf(problems);
    }

    private static <T> List<T> list(JsonObject file, String key, Class<T> type, List<String> problems) {
        if (!(file.get(key) instanceof JsonArray array)) {
            problems.add("\"" + key + "\" is missing or not a list");
            return List.of();
        }
        List<T> result = new ArrayList<>();
        for (JsonElement element : array) {
            try {
                Optional.ofNullable(GSON.fromJson(element, type)).ifPresent(result::add);
            } catch (RuntimeException e) {
                problems.add("skipped an unreadable entry in \"" + key + "\"");
            }
        }
        return result;
    }

    /** The text to write to disk, if anything changed since the last call. */
    public Optional<String> takeUnsaved() {
        if (!unsaved) {
            return Optional.empty();
        }
        unsaved = false;
        JsonObject file = new JsonObject();
        file.addProperty("version", VERSION);
        file.add("blocks", GSON.toJsonTree(entries.values()));
        file.add("matches", GSON.toJsonTree(snapshots));
        return Optional.of(GSON.toJson(file));
    }

    /** Counts one identification of each block. Pattern and area may be blank if unknown. */
    public void identify(Collection<String> blocks, Source source, String pattern, String area) {
        long now = clock.getAsLong();
        for (String block : blocks) {
            Entry old = entries.getOrDefault(block, new Entry(block, now, now, 0, Map.of(), List.of(), List.of()));
            entries.put(block, old.plus(now, source, pattern, area));
            unsaved = true;
        }
    }

    /** The blocks in the form they are shared in: without times, and without the match snapshots, which hold lobby ids. */
    public List<SharedBlock> toShare() {
        return entries(Order.COUNT).stream().map(entry -> new SharedBlock(entry.block(), entry.count(), entry.patterns(), entry.areas())).toList();
    }

    /**
     * Takes over blocks from another player. A block that is already known keeps its own counts and gains the other
     * player's patterns and areas, so importing the same share twice changes nothing.
     *
     * @param replace forget all own blocks first; the match snapshots stay
     * @return how many blocks are new
     */
    public int addShared(Collection<SharedBlock> blocks, boolean replace) {
        if (replace) {
            entries.clear();
        }
        long now = clock.getAsLong();
        int added = 0;
        for (SharedBlock shared : blocks) {
            Entry old = entries.get(shared.block());
            if (old == null) {
                added++;
                old = new Entry(shared.block(), now, now, shared.count(), Map.of(Source.SHARED.id, shared.count()), List.of(), List.of());
            }
            entries.put(shared.block(), new Entry(old.block(), old.firstSeen(), old.lastSeen(), old.count(), old.sources(),
                    union(old.patterns(), shared.patterns()), union(old.areas(), shared.areas())));
        }
        unsaved = true;
        return added;
    }

    private static List<String> union(List<String> a, List<String> b) {
        TreeSet<String> all = new TreeSet<>(a);
        all.addAll(b);
        return List.copyOf(all);
    }

    /** Notes that already identified blocks are now part of a pattern, without counting them again. */
    public void usedFor(Collection<String> blocks, String pattern) {
        for (String block : blocks) {
            unsaved |= entries.computeIfPresent(block, (id, old) -> new Entry(id, old.firstSeen(), old.lastSeen(), old.count(),
                    old.sources(), with(old.patterns(), pattern), old.areas())) != null;
        }
    }

    /**
     * Records a match: a snapshot of it, and one identification of each of its blocks. A spot that was recorded before
     * in this lobby is not counted again; only its snapshot is replaced if the cluster is larger now.
     */
    public void confirm(Match match, String area, String lobby) {
        Snapshot snapshot = new Snapshot(clock.getAsLong(), match.pattern().fullName(), area, lobby, match.box().center(),
                match.box(), match.blocks(), match.histogram());
        for (int i = 0; i < snapshots.size(); i++) {
            if (snapshots.get(i).sameSpot(snapshot)) {
                if (snapshot.blocks() > snapshots.get(i).blocks()) {
                    snapshots.set(i, snapshot);
                    unsaved = true;
                }
                return;
            }
        }
        snapshots.add(snapshot);
        if (snapshots.size() > MAX_SNAPSHOTS) {
            snapshots.removeFirst();
        }
        identify(match.histogram().keySet(), Source.MATCH, match.pattern().fullName(), area);
        unsaved = true;
    }

    public List<Entry> entries(Order order) {
        return entries.values().stream().sorted(order.comparator).toList();
    }

    public List<Snapshot> snapshots() {
        return List.copyOf(snapshots);
    }

    public void delete(String block) {
        unsaved |= entries.remove(block) != null;
    }

    /** Forgets all blocks and all match snapshots. */
    public void clear() {
        entries.clear();
        snapshots.clear();
        unsaved = true;
    }

    /** A plain-text summary for people. */
    public String export() {
        StringBuilder out = new StringBuilder("Hollows Patterns: identified blocks\nWritten ").append(time(clock.getAsLong()))
                .append("\n\n== ").append(entries.size()).append(" blocks, most identified first ==\n");
        for (Entry entry : entries(Order.COUNT)) {
            out.append('\n').append(entry.block()).append("  x").append(entry.count()).append("\n  sources : ").append(counts(entry.sources()))
                    .append("\n  first   : ").append(time(entry.firstSeen())).append("\n  last    : ").append(time(entry.lastSeen()))
                    .append("\n  patterns: ").append(orNone(entry.patterns())).append("\n  areas   : ").append(orNone(entry.areas())).append('\n');
        }
        out.append("\n== ").append(snapshots.size()).append(" matches, oldest first ==\n");
        for (Snapshot s : snapshots) {
            Box b = s.box();
            out.append('\n').append(s.pattern()).append("  ").append(time(s.time())).append("\n  area  : ").append(s.area().isBlank() ? "-" : s.area())
                    .append("\n  lobby : ").append(s.lobby() == null ? "-" : s.lobby()).append("\n  centre: ").append(s.center())
                    .append("\n  box   : ").append(b.minX()).append(' ').append(b.minY()).append(' ').append(b.minZ()).append(" to ")
                    .append(b.maxX()).append(' ').append(b.maxY()).append(' ').append(b.maxZ())
                    .append("\n  blocks: ").append(s.blocks()).append(" (").append(counts(s.histogram())).append(")\n");
        }
        return out.toString();
    }

    private static String counts(Map<String, Integer> counts) {
        return String.join(", ", counts.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .map(entry -> BlockIds.shorten(entry.getKey()) + " x" + entry.getValue()).toList());
    }

    private static String orNone(List<String> values) {
        return values.isEmpty() ? "-" : String.join("; ", values);
    }

    private static String time(long millis) {
        return Instant.ofEpochMilli(millis).truncatedTo(ChronoUnit.SECONDS).toString();
    }

    private static List<String> with(List<String> values, String value) {
        if (value.isBlank()) {
            return values;
        }
        TreeSet<String> all = new TreeSet<>(values);
        all.add(value);
        return List.copyOf(all);
    }

    private static boolean hasNull(Collection<?> values) {
        return values.stream().anyMatch(Objects::isNull);
    }
}
