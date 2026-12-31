package dev.hollows.debugdump.util;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.IntPredicate;

/**
 * Dense snapshot of block ids in a box, filled on the client thread and analysed off it.
 * Every cell starts as {@link #UNLOADED}.
 */
public final class BlockGrid {
    public static final String UNLOADED = "(unloaded)";
    public static final String AIR = "(air)";

    /** A group of blocks in which each block is within the chosen gap of another. */
    public record Cluster(int count, Box box, Map<String, Integer> blocks) {
    }

    private final int minX;
    private final int minY;
    private final int minZ;
    private final int sizeX;
    private final int sizeY;
    private final int sizeZ;
    private final short[] cells;
    private final List<String> palette = new ArrayList<>(List.of(UNLOADED, AIR));
    private final Map<String, Short> paletteIndex = new HashMap<>(Map.of(UNLOADED, (short) 0, AIR, (short) 1));

    public BlockGrid(int minX, int minY, int minZ, int sizeX, int sizeY, int sizeZ) {
        this.minX = minX;
        this.minY = minY;
        this.minZ = minZ;
        this.sizeX = sizeX;
        this.sizeY = sizeY;
        this.sizeZ = sizeZ;
        this.cells = new short[Math.multiplyExact(Math.multiplyExact(sizeX, sizeY), sizeZ)];
    }

    public void set(int x, int y, int z, String id) {
        Short index = paletteIndex.get(id);
        if (index == null) {
            index = (short) palette.size();
            palette.add(id);
            paletteIndex.put(id, index);
        }
        cells[((x - minX) * sizeZ + (z - minZ)) * sizeY + (y - minY)] = index;
    }

    public int minY() {
        return minY;
    }

    public int maxY() {
        return minY + sizeY - 1;
    }

    public int volume() {
        return cells.length;
    }

    /** Count per layer for each id, most common id first; includes the air and unloaded pseudo-ids. */
    public Map<String, int[]> layers() {
        int[][] counts = new int[palette.size()][sizeY];
        for (int i = 0; i < cells.length; i++) {
            counts[cells[i]][i % sizeY]++;
        }
        List<Integer> order = new ArrayList<>();
        int[] totals = new int[counts.length];
        for (int p = 0; p < counts.length; p++) {
            totals[p] = sum(counts[p]);
            if (totals[p] > 0) {
                order.add(p);
            }
        }
        order.sort(Comparator.<Integer>comparingInt(p -> -totals[p]).thenComparing(palette::get));
        Map<String, int[]> result = new LinkedHashMap<>();
        for (int p : order) {
            result.put(palette.get(p), counts[p]);
        }
        return result;
    }

    public static int sum(int[] values) {
        int total = 0;
        for (int value : values) {
            total += value;
        }
        return total;
    }

    /** Bounding box of every loaded, non-air block. */
    public Box solidBox() {
        return box(p -> p > 1);
    }

    public Box familyBox(BlockFamily family) {
        return box(familyFilter(family));
    }

    private Box box(IntPredicate filter) {
        Box box = new Box();
        for (int i = 0; i < cells.length; i++) {
            if (filter.test(cells[i])) {
                include(box, i);
            }
        }
        return box;
    }

    /**
     * Clusters of one family, or of all families together when {@code family} is null, largest first.
     *
     * @param gap largest per-axis distance at which two blocks still belong together (1 = touching)
     */
    public List<Cluster> clusters(BlockFamily family, int gap) {
        IntPredicate filter = familyFilter(family);
        BitSet open = new BitSet(cells.length);
        for (int i = 0; i < cells.length; i++) {
            if (filter.test(cells[i])) {
                open.set(i);
            }
        }
        List<Cluster> clusters = new ArrayList<>();
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        for (int start = open.nextSetBit(0); start >= 0; start = open.nextSetBit(start)) {
            open.clear(start);
            queue.add(start);
            clusters.add(flood(queue, open, gap));
        }
        clusters.sort(Comparator.comparingInt((Cluster c) -> -c.count()));
        return clusters;
    }

    private Cluster flood(ArrayDeque<Integer> queue, BitSet open, int gap) {
        Box box = new Box();
        Map<String, Integer> blocks = new TreeMap<>();
        int count = 0;
        while (!queue.isEmpty()) {
            int cell = queue.remove();
            count++;
            include(box, cell);
            blocks.merge(palette.get(cells[cell]), 1, Integer::sum);
            int y = cell % sizeY;
            int z = cell / sizeY % sizeZ;
            int x = cell / sizeY / sizeZ;
            int yFrom = Math.max(0, y - gap);
            int yTo = Math.min(sizeY - 1, y + gap);
            for (int nx = Math.max(0, x - gap); nx <= Math.min(sizeX - 1, x + gap); nx++) {
                for (int nz = Math.max(0, z - gap); nz <= Math.min(sizeZ - 1, z + gap); nz++) {
                    int column = (nx * sizeZ + nz) * sizeY;
                    for (int n = open.nextSetBit(column + yFrom); n >= 0 && n <= column + yTo; n = open.nextSetBit(n + 1)) {
                        open.clear(n);
                        queue.add(n);
                    }
                }
            }
        }
        return new Cluster(count, box, blocks);
    }

    private IntPredicate familyFilter(BlockFamily family) {
        boolean[] accepted = new boolean[palette.size()];
        for (int p = 2; p < accepted.length; p++) {
            BlockFamily actual = BlockFamily.of(palette.get(p));
            accepted[p] = family == null ? actual != null : actual == family;
        }
        return p -> accepted[p];
    }

    private void include(Box box, int cell) {
        box.include(minX + cell / sizeY / sizeZ, minY + cell % sizeY, minZ + cell / sizeY % sizeZ);
    }
}
