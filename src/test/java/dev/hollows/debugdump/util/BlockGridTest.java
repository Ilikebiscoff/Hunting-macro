package dev.hollows.debugdump.util;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class BlockGridTest {
    /** 10 x 5 x 8 box at (-5, 60, 100); air except where set. */
    private static BlockGrid airGrid() {
        BlockGrid grid = new BlockGrid(-5, 60, 100, 10, 5, 8);
        for (int x = -5; x < 5; x++) {
            for (int y = 60; y < 65; y++) {
                for (int z = 100; z < 108; z++) {
                    grid.set(x, y, z, BlockGrid.AIR);
                }
            }
        }
        return grid;
    }

    @Test
    void countsPerLayerMostCommonFirst() {
        BlockGrid grid = airGrid();
        grid.set(-5, 60, 100, "minecraft:stone");
        grid.set(4, 60, 107, "minecraft:stone");
        grid.set(0, 64, 103, "minecraft:stone");
        grid.set(0, 62, 103, "minecraft:granite");
        Map<String, int[]> layers = grid.layers();
        assertEquals(List.of(BlockGrid.AIR, "minecraft:stone", "minecraft:granite"), List.copyOf(layers.keySet()));
        assertArrayEquals(new int[] {2, 0, 0, 0, 1}, layers.get("minecraft:stone"));
        assertEquals(396, BlockGrid.sum(layers.get(BlockGrid.AIR)));
        assertEquals("(-5, 60, 100) -> (4, 64, 107), size 10 x 5 x 8", grid.solidBox().toString());
    }

    @Test
    void unsetCellsAreUnloadedNotAir() {
        BlockGrid grid = new BlockGrid(0, 0, 0, 2, 2, 2);
        grid.set(0, 0, 0, BlockGrid.AIR);
        assertEquals(7, BlockGrid.sum(grid.layers().get(BlockGrid.UNLOADED)));
        assertTrue(grid.solidBox().isEmpty());
    }

    @Test
    void clustersSplitOnGapAndDoNotWrapAcrossColumns() {
        BlockGrid grid = airGrid();
        grid.set(-5, 60, 100, "minecraft:granite");
        grid.set(-3, 61, 100, "minecraft:polished_granite_stairs");
        grid.set(0, 61, 100, "minecraft:granite");
        grid.set(4, 64, 107, "minecraft:coarse_dirt");
        // The top of one column and the bottom of the next are adjacent in memory but 4 apart in the world.
        List<BlockGrid.Cluster> granite = grid.clusters(BlockFamily.GRANITE, 2);
        assertEquals(List.of(2, 1), granite.stream().map(BlockGrid.Cluster::count).toList());
        assertEquals("(-5, 60, 100) -> (-3, 61, 100), size 3 x 2 x 1", granite.getFirst().box().toString());
        assertEquals(3, grid.clusters(null, 2).size());

        BlockGrid wrap = airGrid();
        wrap.set(0, 64, 100, "minecraft:granite");
        wrap.set(0, 60, 101, "minecraft:granite");
        assertEquals(2, wrap.clusters(BlockFamily.GRANITE, 2).size());
    }

    @Test
    void familiesMatchTheIntendedBlocks() {
        assertEquals(BlockFamily.GRANITE, BlockFamily.of("minecraft:polished_granite_slab"));
        assertEquals(BlockFamily.JUNGLE_PLANKS, BlockFamily.of("minecraft:jungle_stairs"));
        assertEquals(BlockFamily.STONE_BRICKS, BlockFamily.of("minecraft:mossy_stone_brick_wall"));
        assertEquals(BlockFamily.VINES, BlockFamily.of("minecraft:vine"));
        assertEquals(BlockFamily.TERRACOTTA, BlockFamily.of("minecraft:red_glazed_terracotta"));
        assertNull(BlockFamily.of("minecraft:polished_blackstone_bricks"));
        assertNull(BlockFamily.of("minecraft:jungle_leaves"));
        assertNull(BlockFamily.of("minecraft:stone"));
    }

    @Test
    void reportRendersAllSections() {
        BlockGrid grid = airGrid();
        grid.set(0, 62, 103, "minecraft:granite");
        BlockReport report = new BlockReport(grid, 0, 61, 104, 4);
        assertTrue(report.text().contains("y relative to player +1..+1"), report.text());
        assertTrue(report.csv().contains("62,1,minecraft:granite,1\n"));
    }
}
