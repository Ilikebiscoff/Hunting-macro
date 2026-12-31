package dev.hollows.patterns.core;

import dev.hollows.patterns.core.Succession.Spot;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;
import java.util.stream.IntStream;

/**
 * Finds the clusters of one pattern in a snapshot of sections. Blocks of growing groups that touch each other (at most
 * {@code gap} blocks apart, counted along the axes) form a cluster. Blocks of the other groups are then counted where
 * they touch that cluster. So every required group really does touch the rest of the match.
 *
 * <p>If the pattern has a sequence, blocks of its groups count only if they lie on a run of touching blocks in that
 * order. This is decided before clusters are formed, so a sequence may well contain a block that is everywhere.
 */
public final class PatternScan {
    private static final int FORBIDDEN = 1 << 31;
    private static final int CANCEL_CHECK_MASK = 0xFFF;
    private static final int NEAR_MISSES = 3;
    private static final int MAX_REJECTED = 1000;
    private static final int DISCARD_STEP = 1 << 16;
    /** Looking for a run of different blocks gives up here, and then assumes that there is one. */
    private static final int MAX_RUN_STEPS = 200_000;
    private static final int[] NO_RUNS = new int[SectionCells.SIZE];

    /**
     * @param found      blocks of each group anywhere in the snapshot, inside the Y range
     * @param clusters   how many clusters of growing blocks there are
     * @param nearMisses why the largest rejected clusters were rejected
     */
    public record Result(PatternDef pattern, List<Match> matches, int[] found, int clusters, List<String> nearMisses) {
    }

    private record Rejected(int blocks, String reason) {
        static final Comparator<Rejected> LARGEST_FIRST = Comparator.comparingInt(Rejected::blocks).reversed();
    }

    /** One section with its cells translated to group bits. */
    private static final class Section {
        final SectionCells cells;
        final int[] masks;
        /** By palette code; bit i: the block may be number i + 1 of the sequence. */
        final int[] steps;
        final long[] visited = new long[SectionCells.SIZE / 64];
        /** Bit i: a run of the first i + 1 blocks of the sequence can end here. */
        int[] forward = NO_RUNS;
        /** Bit i: the block is number i + 1 of a complete run. */
        int[] runs = NO_RUNS;

        Section(SectionCells cells, int[] masks, int[] steps) {
            this.cells = cells;
            this.masks = masks;
            this.steps = steps;
        }

        int rawMask(int index) {
            return masks[cells.codes()[index] & 0xFF];
        }

        int stepMask(int index) {
            return steps[cells.codes()[index] & 0xFF];
        }

        /** Only for a cell whose mask is not 0. */
        String id(int index) {
            return cells.palette()[(cells.codes()[index] & 0xFF) - 1];
        }
    }

    private final PatternDef pattern;
    private final BooleanSupplier cancelled;
    private final Map<Long, Section> sections = new HashMap<>();
    private final int growMask;
    private final int touchMask;
    private final int[] offsets;
    /** The group bit of each block in the sequence. */
    private final int[] order;
    private final int orderMask;
    /** One bit for each step of the sequence. */
    private final int allSteps;
    private Section last;
    private long lastKey;

    /** The current cluster as x, y, z triples; doubles as the search queue. */
    private int[] cluster = new int[3 * 1024];
    private int clusterSize;
    /** The blocks of the current cluster that satisfy the sequence. */
    private List<Spot> chain = List.of();
    /** Blocks of an oversized cluster that are no longer in the array. */
    private int discarded;

    private PatternScan(PatternDef pattern, Iterable<SectionCells> snapshot, BooleanSupplier cancelled) {
        this.pattern = pattern;
        this.cancelled = cancelled;
        Map<String, Integer> bits = new HashMap<>();
        int grow = 0;
        int touch = 0;
        for (int g = 0; g < pattern.groups().size(); g++) {
            BlockGroup group = pattern.groups().get(g);
            int bit = 1 << g;
            group.blocks().forEach(id -> bits.merge(id, bit, (a, b) -> a | b));
            if (group.grows()) {
                grow |= bit;
            } else {
                touch |= bit;
            }
        }
        pattern.mustNot().forEach(id -> bits.merge(id, FORBIDDEN, (a, b) -> a | b));
        this.growMask = grow;
        this.touchMask = touch;
        this.order = pattern.sequence().stream().mapToInt(number -> 1 << (number - 1)).toArray();
        this.orderMask = Arrays.stream(order).reduce(0, (a, b) -> a | b);
        this.allSteps = order.length == 0 ? 0 : -1 >>> (Integer.SIZE - order.length);
        Map<String, Integer> stepBits = new HashMap<>();
        for (int i = 0; i < order.length; i++) {
            int bit = 1 << i;
            pattern.stepBlocks(i).forEach(id -> stepBits.merge(id, bit, (a, b) -> a | b));
        }
        this.offsets = offsets(pattern.gap() + 1);
        for (SectionCells cells : snapshot) {
            int[] masks = new int[cells.palette().length + 1];
            int[] steps = new int[masks.length];
            int any = 0;
            for (int i = 1; i < masks.length; i++) {
                masks[i] = bits.getOrDefault(cells.palette()[i - 1], 0);
                steps[i] = stepBits.getOrDefault(cells.palette()[i - 1], 0);
                any |= masks[i];
            }
            if (any != 0) {
                sections.put(cells.key(), new Section(cells, masks, steps));
            }
        }
        findRuns();
    }

    private interface Cell {
        void accept(Section section, int index, int x, int y, int z);
    }

    /** Marks the blocks that lie on a complete run: forward from the first block, then back from the last. */
    private void findRuns() {
        List<Section> candidates = sections.values().stream().filter(this::mayHaveRun).toList();
        candidates.forEach(section -> section.forward = new int[SectionCells.SIZE]);
        for (int i = 0; i < order.length; i++) {
            int position = i;
            forEach(candidates, i, (section, index, x, y, z) -> {
                if (position == 0 || touchesRun(x, y, z, position - 1, false)) {
                    section.forward[index] |= 1 << position;
                }
            });
        }
        candidates.forEach(section -> section.runs = new int[SectionCells.SIZE]);
        for (int i = order.length - 1; i >= 0; i--) {
            int position = i;
            forEach(candidates, i, (section, index, x, y, z) -> {
                if ((section.forward[index] >> position & 1) != 0
                        && (position == order.length - 1 || touchesRun(x, y, z, position + 1, true))) {
                    section.runs[index] |= 1 << position;
                }
            });
        }
        candidates.forEach(section -> section.forward = NO_RUNS);
    }

    /** A cheap test on palettes: are blocks for all steps of the sequence within reach of this section? */
    private boolean mayHaveRun(Section section) {
        if (Arrays.stream(section.steps).allMatch(steps -> steps == 0)) {
            return false;
        }
        int reach = ((order.length - 1) * (pattern.gap() + 1) + 15) / 16;
        int near = 0;
        for (int x = -reach; x <= reach; x++) {
            for (int y = -reach; y <= reach; y++) {
                for (int z = -reach; z <= reach; z++) {
                    Section other = sections.get(SectionCells.key(section.cells.x() + x, section.cells.y() + y, section.cells.z() + z));
                    for (int steps : other == null ? new int[0] : other.steps) {
                        near |= steps;
                    }
                }
            }
        }
        return near == allSteps;
    }

    private void forEach(List<Section> candidates, int step, Cell action) {
        for (Section section : candidates) {
            if (cancelled.getAsBoolean()) {
                return;
            }
            for (int i = 0; i < SectionCells.SIZE; i++) {
                int y = (section.cells.y() << 4) + (i >> 8);
                if ((section.stepMask(i) >> step & 1) != 0 && y >= pattern.minY() && y <= pattern.maxY()) {
                    action.accept(section, i, (section.cells.x() << 4) + (i & 15), y, (section.cells.z() << 4) + (i >> 4 & 15));
                }
            }
        }
    }

    private boolean touchesRun(int x, int y, int z, int position, boolean complete) {
        for (int o = 0; o < offsets.length; o += 3) {
            int nx = x + offsets[o];
            int ny = y + offsets[o + 1];
            int nz = z + offsets[o + 2];
            if (find(nx, ny, nz) && ((complete ? last.runs : last.forward)[SectionCells.index(nx, ny, nz)] >> position & 1) != 0) {
                return true;
            }
        }
        return false;
    }

    /** The marks allow a run to use one block twice (X Y X with a single X). This looks for one that does not, and keeps it. */
    private boolean hasRunOfDifferentBlocks() {
        int[] path = new int[order.length * 3];
        int[] steps = {0};
        for (int i = 0; i < clusterSize; i++) {
            if (extendRun(path, 0, cluster[i * 3], cluster[i * 3 + 1], cluster[i * 3 + 2], steps)) {
                // Not kept if the search gave up.
                chain = steps[0] > MAX_RUN_STEPS ? List.of() : IntStream.range(0, order.length)
                        .mapToObj(n -> new Spot(path[n * 3], path[n * 3 + 1], path[n * 3 + 2])).toList();
                return true;
            }
        }
        return false;
    }

    private boolean extendRun(int[] path, int position, int x, int y, int z, int[] steps) {
        if (!find(x, y, z) || (last.runs[SectionCells.index(x, y, z)] >> position & 1) == 0) {
            return false;
        }
        for (int i = 0; i < position; i++) {
            if (path[i * 3] == x && path[i * 3 + 1] == y && path[i * 3 + 2] == z) {
                return false;
            }
        }
        path[position * 3] = x;
        path[position * 3 + 1] = y;
        path[position * 3 + 2] = z;
        if (position == order.length - 1 || ++steps[0] > MAX_RUN_STEPS) {
            return true;
        }
        for (int o = 0; o < offsets.length; o += 3) {
            if (extendRun(path, position + 1, x + offsets[o], y + offsets[o + 1], z + offsets[o + 2], steps)) {
                return true;
            }
        }
        return false;
    }

    /** The groups a block counts for. */
    private int mask(Section section, int index) {
        int mask = section.rawMask(index);
        if ((mask & orderMask) == 0) {
            return mask;
        }
        int result = mask & ~orderMask;
        for (int runs = section.runs[index]; runs != 0; runs &= runs - 1) {
            result |= order[Integer.numberOfTrailingZeros(runs)];
        }
        return result;
    }

    /** @param cancelled checked now and then; once true, the result is incomplete and must be thrown away */
    public static Result run(PatternDef pattern, Iterable<SectionCells> snapshot, BooleanSupplier cancelled) {
        if (!pattern.isComplete()) {
            return new Result(pattern, List.of(), new int[pattern.groups().size()], 0, List.of("a group has no blocks"));
        }
        return new PatternScan(pattern, snapshot, cancelled).run();
    }

    /** Every offset at most {@code reach} steps away along the axes, without the zero offset. */
    private static int[] offsets(int reach) {
        List<int[]> list = new ArrayList<>();
        for (int x = -reach; x <= reach; x++) {
            for (int y = -reach; y <= reach; y++) {
                for (int z = -reach; z <= reach; z++) {
                    int steps = Math.abs(x) + Math.abs(y) + Math.abs(z);
                    if (steps > 0 && steps <= reach) {
                        list.add(new int[] {x, y, z});
                    }
                }
            }
        }
        return list.stream().flatMapToInt(Arrays::stream).toArray();
    }

    private Result run() {
        List<Match> matches = new ArrayList<>();
        List<Rejected> rejected = new ArrayList<>();
        int[] found = new int[pattern.groups().size()];
        int clusters = 0;
        for (Section section : sections.values()) {
            if (cancelled.getAsBoolean()) {
                break;
            }
            for (int i = 0; i < SectionCells.SIZE; i++) {
                int y = (section.cells.y() << 4) + (i >> 8);
                int mask = section.rawMask(i);
                if (mask == 0 || y < pattern.minY() || y > pattern.maxY()) {
                    continue;
                }
                addBits(found, mask);
                if ((mask(section, i) & growMask) != 0 && visit(section, i)) {
                    clusters++;
                    examine((section.cells.x() << 4) + (i & 15), y, (section.cells.z() << 4) + (i >> 4 & 15), matches, rejected);
                }
            }
        }
        matches.sort(Comparator.comparingInt(Match::blocks).reversed());
        List<String> misses = rejected.stream().sorted(Rejected.LARGEST_FIRST).limit(NEAR_MISSES).map(Rejected::reason).toList();
        return new Result(pattern, List.copyOf(matches), found, clusters, misses);
    }

    /** Collects the whole cluster around an unvisited growing block and tests the rules on it. */
    private void examine(int startX, int startY, int startZ, List<Match> matches, List<Rejected> rejected) {
        int[] counts = new int[pattern.groups().size()];
        Box box = collect(startX, startY, startZ, counts);
        if (box == null) {
            return;
        }
        Map<String, Integer> histogram = new TreeMap<>();
        int blocks = discarded + clusterSize;
        String reason = box.longestSide() > pattern.maxExtent()
                ? "it is " + box.longestSide() + " blocks long, over the limit of " + pattern.maxExtent()
                : missing(counts, growMask);
        if (reason == null) {
            blocks += countTouching(counts, histogram);
            reason = missing(counts, touchMask);
        }
        if (reason == null && order.length > 0 && !hasRunOfDifferentBlocks()) {
            reason = "it has no " + order.length + " different blocks in the right order";
        }
        if (reason == null && blocks < pattern.minBlocks()) {
            reason = "it is smaller than " + pattern.minBlocks() + " blocks";
        }
        if (reason == null && pattern.maxBlocks() > 0 && blocks > pattern.maxBlocks()) {
            reason = "it is bigger than " + pattern.maxBlocks() + " blocks";
        }
        if (reason == null) {
            reason = forbiddenIn(box.grow(pattern.gap() + 1));
        }
        if (reason == null) {
            matches.add(new Match(pattern, box, blocks, histogram, chain));
            return;
        }
        rejected.add(new Rejected(blocks, blocks + " blocks at " + box.center() + ": " + reason));
        if (rejected.size() > MAX_REJECTED) {
            rejected.sort(Rejected.LARGEST_FIRST);
            rejected.subList(NEAR_MISSES, rejected.size()).clear();
        }
    }

    /**
     * Fills {@link #cluster} and the counts of the growing groups; null if cancelled. Terrain can form clusters of
     * millions of blocks, so once a cluster is over the length limit its finished blocks are not kept.
     */
    private Box collect(int startX, int startY, int startZ, int[] counts) {
        chain = List.of();
        clusterSize = 0;
        discarded = 0;
        push(startX, startY, startZ);
        int minX = startX;
        int minY = startY;
        int minZ = startZ;
        int maxX = startX;
        int maxY = startY;
        int maxZ = startZ;
        for (int head = 0; head < clusterSize; head++) {
            if ((head & CANCEL_CHECK_MASK) == CANCEL_CHECK_MASK && cancelled.getAsBoolean()) {
                return null;
            }
            if (head == DISCARD_STEP && Math.max(maxX - minX, Math.max(maxY - minY, maxZ - minZ)) >= pattern.maxExtent()) {
                clusterSize -= head;
                discarded += head;
                System.arraycopy(cluster, head * 3, cluster, 0, clusterSize * 3);
                head = 0;
            }
            int x = cluster[head * 3];
            int y = cluster[head * 3 + 1];
            int z = cluster[head * 3 + 2];
            minX = Math.min(minX, x);
            minY = Math.min(minY, y);
            minZ = Math.min(minZ, z);
            maxX = Math.max(maxX, x);
            maxY = Math.max(maxY, y);
            maxZ = Math.max(maxZ, z);
            addBits(counts, maskAt(x, y, z) & growMask);
            for (int o = 0; o < offsets.length; o += 3) {
                int nx = x + offsets[o];
                int ny = y + offsets[o + 1];
                int nz = z + offsets[o + 2];
                if ((maskAt(nx, ny, nz) & growMask) != 0 && visit(last, SectionCells.index(nx, ny, nz))) {
                    push(nx, ny, nz);
                }
            }
        }
        return new Box(minX, minY, minZ, maxX, maxY, maxZ);
    }

    private String missing(int[] counts, int groupMask) {
        for (int g = 0; g < counts.length; g++) {
            BlockGroup group = pattern.groups().get(g);
            if ((groupMask >> g & 1) != 0 && counts[g] < group.minCount()) {
                return "it has " + counts[g] + " of " + group.minCount() + " " + group.describe();
            }
        }
        return null;
    }

    /** Counts blocks of the non-growing groups that touch the cluster, each once, and builds the histogram. */
    private int countTouching(int[] counts, Map<String, Integer> histogram) {
        Map<Long, long[]> seen = new HashMap<>();
        int extra = 0;
        for (int i = 0; i < clusterSize; i++) {
            int x = cluster[i * 3];
            int y = cluster[i * 3 + 1];
            int z = cluster[i * 3 + 2];
            // A block may be in a growing and a non-growing group at once.
            addBits(counts, maskAt(x, y, z) & touchMask);
            histogram.merge(last.id(SectionCells.index(x, y, z)), 1, Integer::sum);
            if (touchMask == 0) {
                continue;
            }
            for (int o = 0; o < offsets.length; o += 3) {
                int nx = x + offsets[o];
                int ny = y + offsets[o + 1];
                int nz = z + offsets[o + 2];
                int mask = maskAt(nx, ny, nz);
                int index = SectionCells.index(nx, ny, nz);
                if ((mask & touchMask) != 0 && (mask & growMask) == 0
                        && set(seen.computeIfAbsent(lastKey, key -> new long[SectionCells.SIZE / 64]), index)) {
                    addBits(counts, mask & touchMask);
                    histogram.merge(last.id(index), 1, Integer::sum);
                    extra++;
                }
            }
        }
        return extra;
    }

    private String forbiddenIn(Box box) {
        if (pattern.mustNot().isEmpty()) {
            return null;
        }
        for (int y = box.minY(); y <= box.maxY(); y++) {
            for (int z = box.minZ(); z <= box.maxZ(); z++) {
                for (int x = box.minX(); x <= box.maxX(); x++) {
                    if ((anyMaskAt(x, y, z) & FORBIDDEN) != 0) {
                        return "it has forbidden " + BlockIds.shorten(last.id(SectionCells.index(x, y, z)));
                    }
                }
            }
        }
        return null;
    }

    private int maskAt(int x, int y, int z) {
        return y < pattern.minY() || y > pattern.maxY() ? 0 : anyMaskAt(x, y, z);
    }

    /** If the result is not 0, {@link #last} is the block's section. */
    private int anyMaskAt(int x, int y, int z) {
        return find(x, y, z) ? mask(last, SectionCells.index(x, y, z)) : 0;
    }

    /** Puts the block's section into {@link #last}. @return false if it holds nothing of interest */
    private boolean find(int x, int y, int z) {
        long key = SectionCells.key(x >> 4, y >> 4, z >> 4);
        if (last == null || key != lastKey) {
            Section section = sections.get(key);
            if (section == null) {
                return false;
            }
            last = section;
            lastKey = key;
        }
        return true;
    }

    private void push(int x, int y, int z) {
        if (clusterSize * 3 == cluster.length) {
            cluster = Arrays.copyOf(cluster, cluster.length * 2);
        }
        cluster[clusterSize * 3] = x;
        cluster[clusterSize * 3 + 1] = y;
        cluster[clusterSize * 3 + 2] = z;
        clusterSize++;
    }

    private static boolean visit(Section section, int index) {
        return set(section.visited, index);
    }

    private static boolean set(long[] bits, int index) {
        long bit = 1L << (index & 63);
        boolean fresh = (bits[index >> 6] & bit) == 0;
        bits[index >> 6] |= bit;
        return fresh;
    }

    private static void addBits(int[] counts, int mask) {
        for (int g = 0; g < counts.length; g++) {
            counts[g] += mask >> g & 1;
        }
    }
}
