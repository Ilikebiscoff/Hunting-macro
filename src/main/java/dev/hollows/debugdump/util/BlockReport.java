package dev.hollows.debugdump.util;

import java.util.List;
import java.util.Map;

/** Text and CSV rendering of a scanned {@link BlockGrid}. */
public final class BlockReport {
    private static final int TOP_BLOCKS = 15;
    private static final int TOP_CLUSTERS = 5;
    private static final int CLUSTER_GAP = 2;

    private final BlockGrid grid;
    private final Map<String, int[]> layers;
    private final int centerX;
    private final int centerY;
    private final int centerZ;
    private final int radius;

    public BlockReport(BlockGrid grid, int centerX, int centerY, int centerZ, int radius) {
        this.grid = grid;
        this.layers = grid.layers();
        this.centerX = centerX;
        this.centerY = centerY;
        this.centerZ = centerZ;
        this.radius = radius;
    }

    private static boolean isBlock(String id) {
        return !id.equals(BlockGrid.AIR) && !id.equals(BlockGrid.UNLOADED);
    }

    /** Every block id and layer with a non-zero count. */
    public String csv() {
        StringBuilder out = new StringBuilder("y,y_relative_to_player,block,count\n");
        for (int y = grid.maxY(); y >= grid.minY(); y--) {
            for (Map.Entry<String, int[]> entry : layers.entrySet()) {
                int count = entry.getValue()[y - grid.minY()];
                if (count > 0) {
                    out.append(TextUtil.csvRow(y, y - centerY, entry.getKey(), count)).append('\n');
                }
            }
        }
        return out.toString();
    }

    public String text() {
        StringBuilder out = new StringBuilder();
        int unloaded = total(BlockGrid.UNLOADED);
        out.append("# center: ").append(centerX).append(' ').append(centerY).append(' ').append(centerZ)
                .append("\n# radius: ").append(radius).append(" (cube, clipped to the world height)\n");
        out.append("\nscanned ").append(grid.volume()).append(" positions, y ").append(grid.minY()).append("..").append(grid.maxY())
                .append("; air ").append(total(BlockGrid.AIR)).append("; in unloaded chunks ").append(unloaded).append('\n');
        if (unloaded > 0) {
            out.append("WARNING: part of the cube was not loaded, so counts and boxes are incomplete.\n");
        }
        out.append("non-air bounding box: ").append(grid.solidBox()).append('\n');

        out.append("\n== Histogram ==\n");
        layers.forEach((id, counts) -> {
            if (isBlock(id)) {
                out.append(TextUtil.fmt("%8d  %s%n", BlockGrid.sum(counts), id));
            }
        });
        appendFamilies(out);
        appendProfile(out);
        return out.toString();
    }

    private void appendFamilies(StringBuilder out) {
        out.append("\n== Structure blocks ==\n");
        out.append("clusters: blocks at most ").append(CLUSTER_GAP).append(" apart on each axis; largest ")
                .append(TOP_CLUSTERS).append(" shown\n");
        for (BlockFamily family : BlockFamily.values()) {
            out.append("\n-- ").append(family).append(" --\n");
            Box box = grid.familyBox(family);
            if (box.isEmpty()) {
                out.append("none\n");
                continue;
            }
            layers.forEach((id, counts) -> {
                if (isBlock(id) && BlockFamily.of(id) == family) {
                    out.append(TextUtil.fmt("%8d  %s%n", BlockGrid.sum(counts), id));
                }
            });
            out.append("bounding box of all: ").append(box).append('\n');
            appendClusters(out, grid.clusters(family, CLUSTER_GAP));
        }
        out.append("\n-- ALL STRUCTURE BLOCKS TOGETHER --\n");
        appendClusters(out, grid.clusters(null, CLUSTER_GAP));
    }

    private void appendClusters(StringBuilder out, List<BlockGrid.Cluster> clusters) {
        out.append(clusters.size()).append(" cluster(s)\n");
        clusters.stream().limit(TOP_CLUSTERS).forEach(cluster -> out.append(TextUtil.fmt(
                "  %d blocks  %s  y relative to player %+d..%+d%n      %s%n", cluster.count(), cluster.box(),
                cluster.box().minY() - centerY, cluster.box().maxY() - centerY, cluster.blocks())));
    }

    private void appendProfile(StringBuilder out) {
        List<String> top = layers.keySet().stream().filter(BlockReport::isBlock).limit(TOP_BLOCKS).toList();
        out.append("\n== Count per layer, top ").append(TOP_BLOCKS).append(" blocks (all blocks are in blocks-by-y.csv) ==\n");
        for (int i = 0; i < top.size(); i++) {
            out.append(TextUtil.fmt("[%d] %s%n", i + 1, top.get(i)));
        }
        out.append("     y    rel");
        for (int i = 0; i < top.size(); i++) {
            out.append(TextUtil.fmt("%7s", "[" + (i + 1) + "]"));
        }
        out.append('\n');
        for (int y = grid.maxY(); y >= grid.minY(); y--) {
            out.append(TextUtil.fmt("%6d %+6d", y, y - centerY));
            for (String id : top) {
                out.append(TextUtil.fmt("%7d", layers.get(id)[y - grid.minY()]));
            }
            out.append('\n');
        }
    }

    private int total(String id) {
        int[] counts = layers.get(id);
        return counts == null ? 0 : BlockGrid.sum(counts);
    }
}
