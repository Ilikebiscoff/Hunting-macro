package dev.hollows.patterns.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PatternScanTest {
    private static BlockGroup grows(int min, String... blocks) {
        return new BlockGroup(Stream.of(blocks).map(id -> "minecraft:" + id).toList(), min, true);
    }

    private static BlockGroup touches(int min, String... blocks) {
        return new BlockGroup(Stream.of(blocks).map(id -> "minecraft:" + id).toList(), min, false);
    }

    private static PatternDef pattern(int gap, int minBlocks, int maxBlocks, int maxExtent, List<String> mustNot, BlockGroup... groups) {
        return new PatternDef("p", "P", 0, true, List.of(groups), gap, mustNot, minBlocks, maxBlocks, maxExtent, 0, 200, "");
    }

    private static PatternScan.Result scan(PatternDef pattern, Cells cells) {
        return PatternScan.run(pattern, cells.build(), () -> false);
    }

    private static int matches(PatternDef pattern, Cells cells) {
        return scan(pattern, cells).matches().size();
    }

    @Test
    void separateClustersAreSeparateMatches() {
        PatternDef p = pattern(0, 1, 0, 50, List.of(), grows(8, "granite"));
        PatternScan.Result result = scan(p, new Cells().fill(0, 10, 0, 1, 11, 1, "granite").fill(5, 10, 0, 6, 11, 1, "granite")
                .set(20, 10, 0, "granite"));
        assertEquals(2, result.matches().size());
        assertEquals(3, result.clusters());
        assertEquals(17, result.found()[0]);
        assertEquals(1, result.nearMisses().size());
    }

    @Test
    void clusterCrossesSectionBordersAndNegativeCoordinates() {
        PatternDef p = pattern(0, 1, 0, 50, List.of(), grows(1, "granite"));
        PatternScan.Result result = scan(p, new Cells().fill(-20, 14, -3, 20, 17, 2, "granite"));
        assertEquals(1, result.matches().size());
        assertEquals(new Box(-20, 14, -3, 20, 17, 2), result.matches().getFirst().box());
        assertEquals(41 * 4 * 6, result.matches().getFirst().blocks());
    }

    @ParameterizedTest
    @CsvSource({"0,0,1", "0,1,0", "1,1,1", "1,2,0", "2,2,1", "3,3,1", "3,4,0"})
    void gapIsTheNumberOfBlocksBetween(int gap, int between, int expected) {
        PatternDef p = pattern(gap, 1, 0, 50, List.of(), grows(1, "granite"), grows(1, "jungle_planks"));
        assertEquals(expected, matches(p, new Cells().set(14, 10, 0, "granite").set(15 + between, 10, 0, "jungle_planks")));
    }

    @Test
    void diagonalNeighboursDoNotTouchWithoutAGap() {
        Cells cells = new Cells().set(0, 10, 0, "granite").set(1, 11, 0, "jungle_planks");
        BlockGroup[] groups = {grows(1, "granite"), grows(1, "jungle_planks")};
        assertEquals(0, matches(pattern(0, 1, 0, 50, List.of(), groups), cells));
        assertEquals(1, matches(pattern(1, 1, 0, 50, List.of(), groups), cells));
    }

    @Test
    void groupsThatDoNotTouchAreNoMatch() {
        PatternDef p = pattern(1, 1, 0, 50, List.of(), grows(4, "granite"), touches(1, "vine"));
        Cells apart = new Cells().fill(0, 10, 0, 1, 11, 0, "granite").set(8, 10, 0, "vine");
        assertEquals(0, matches(p, apart));
        assertEquals(1, matches(p, apart.set(2, 10, 0, "vine")));
    }

    @Test
    void touchingGroupsDoNotGrowTheCluster() {
        // A 100 block long hedge along a small tower: only the leaves next to the tower count.
        Cells cells = new Cells().fill(0, 10, 0, 1, 13, 0, "granite").fill(-50, 10, 1, 50, 10, 1, "jungle_leaves");
        PatternScan.Result result = scan(pattern(0, 1, 0, 10, List.of(), grows(8, "granite"), touches(2, "jungle_leaves")), cells);
        assertEquals(1, result.matches().size());
        assertEquals(10, result.matches().getFirst().blocks());
        assertEquals(Map.of("minecraft:granite", 8, "minecraft:jungle_leaves", 2), result.matches().getFirst().histogram());
        assertEquals(0, matches(pattern(0, 1, 0, 10, List.of(), grows(8, "granite"), grows(2, "jungle_leaves")), cells));
    }

    @Test
    void sizeWindow() {
        Cells cells = new Cells().fill(0, 10, 0, 9, 10, 0, "granite");
        BlockGroup group = grows(1, "granite");
        assertEquals(1, matches(pattern(0, 10, 10, 10, List.of(), group), cells));
        assertEquals(0, matches(pattern(0, 11, 0, 10, List.of(), group), cells));
        assertEquals(0, matches(pattern(0, 1, 9, 10, List.of(), group), cells));
        assertEquals(0, matches(pattern(0, 1, 0, 9, List.of(), group), cells));
        assertTrue(scan(pattern(0, 1, 0, 9, List.of(), group), cells).nearMisses().getFirst().contains("10 blocks long"));
    }

    @Test
    void minimumCountPerGroup() {
        Cells cells = new Cells().fill(0, 10, 0, 9, 10, 0, "granite").set(0, 11, 0, "polished_granite").set(1, 11, 0, "jungle_planks");
        assertEquals(1, matches(pattern(0, 1, 0, 50, List.of(), grows(11, "granite", "polished_granite"), grows(1, "jungle_planks")), cells));
        assertEquals(0, matches(pattern(0, 1, 0, 50, List.of(), grows(11, "granite", "polished_granite"), grows(2, "jungle_planks")), cells));
    }

    @Test
    void mustNotBlocksRejectOnlyWhenNear() {
        PatternDef p = pattern(0, 1, 0, 50, List.of("minecraft:sand"), grows(4, "granite"));
        Cells cells = new Cells().fill(0, 10, 0, 3, 10, 0, "granite").set(10, 10, 0, "sand");
        assertEquals(1, matches(p, cells));
        cells.set(2, 11, 0, "sand");
        assertEquals(0, matches(p, cells));
        assertTrue(scan(p, cells).nearMisses().getFirst().contains("forbidden sand"));
    }

    @Test
    void blocksOutsideTheYRangeAreIgnored() {
        PatternDef p = pattern(0, 1, 0, 50, List.of(), grows(1, "granite"));
        PatternScan.Result result = scan(p, new Cells().fill(0, 195, 0, 0, 205, 0, "granite"));
        assertEquals(6, result.matches().getFirst().blocks());
        assertEquals(200, result.matches().getFirst().box().maxY());
    }

    @Test
    void sectionsWithoutPatternBlocksAreSkipped() {
        PatternScan.Result result = scan(pattern(0, 1, 0, 50, List.of(), grows(1, "granite")), new Cells().fill(0, 0, 0, 40, 5, 40, "sand"));
        assertEquals(0, result.clusters());
    }

    @Test
    void incompletePatternNeverMatches() {
        assertEquals(0, matches(pattern(0, 1, 0, 50, List.of(), grows(1, "granite"), grows(1)), new Cells().set(0, 10, 0, "granite")));
    }

    @Test
    void hugeTerrainClusterIsCountedAndRejected() {
        PatternDef p = pattern(1, 1, 0, 64, List.of(), grows(1, "granite"));
        Assertions.assertTimeout(Duration.ofSeconds(20), () -> {
            PatternScan.Result result = scan(p, new Cells().fill(0, 10, 0, 199, 29, 199, "granite"));
            assertEquals(1, result.clusters());
            assertEquals(800_000, result.found()[0]);
            assertTrue(result.nearMisses().getFirst().startsWith("800000 blocks"), result.nearMisses().toString());
        });
    }

    private static PatternDef ordered(int gap, List<Integer> order, BlockGroup... groups) {
        return new PatternDef("p", "P", 0, true, List.of(groups), gap, List.of(), 1, 0, 20, 0, 200, "", order);
    }

    @Test
    void sequenceNeedsTheBlocksInOrder() {
        PatternDef p = ordered(0, List.of(1, 2, 3), grows(1, "gold_block"), grows(1, "iron_block"), grows(1, "sand"));
        assertEquals(1, matches(p, new Cells().set(15, 10, 0, "gold_block").set(16, 10, 0, "iron_block").set(16, 11, 0, "sand")));
        PatternScan.Result wrong = scan(p, new Cells().set(15, 10, 0, "iron_block").set(16, 10, 0, "gold_block").set(17, 10, 0, "sand"));
        assertEquals(0, wrong.matches().size());
    }

    @Test
    void sequenceDoesNotUseOneBlockTwice() {
        PatternDef p = ordered(0, List.of(1, 2, 1), grows(1, "gold_block"), grows(1, "iron_block"));
        Cells cells = new Cells().set(0, 10, 0, "gold_block").set(1, 10, 0, "iron_block");
        assertEquals(0, matches(p, cells));
        assertTrue(scan(p, cells).nearMisses().getFirst().contains("right order"));
        assertEquals(1, matches(p, cells.set(1, 11, 0, "gold_block")));
    }

    @Test
    void sequenceMayContainABlockThatIsEverywhere() {
        // Without the order, 40 x 40 stone would be one cluster far over the length limit.
        Cells cells = new Cells().fill(0, 10, 0, 39, 10, 39, "stone").set(20, 11, 20, "gold_block").set(20, 12, 20, "stone");
        PatternScan.Result result = scan(ordered(0, List.of(1, 2, 1), grows(2, "stone"), grows(1, "gold_block")), cells);
        assertEquals(1, result.matches().size());
        assertEquals(new Box(20, 10, 20, 20, 12, 20), result.matches().getFirst().box());
        assertEquals(0, matches(pattern(0, 1, 0, 20, List.of(), grows(2, "stone"), grows(1, "gold_block")), cells));
    }

    @Test
    void sequenceUsesTheGap() {
        Cells cells = new Cells().set(0, 10, 0, "gold_block").set(3, 10, 0, "iron_block");
        assertEquals(0, matches(ordered(1, List.of(1, 2), grows(1, "gold_block"), grows(1, "iron_block")), cells));
        assertEquals(1, matches(ordered(2, List.of(1, 2), grows(1, "gold_block"), grows(1, "iron_block")), cells));
    }

    @Test
    void cancelledSearchReportsNoMatch() {
        PatternDef p = pattern(0, 1, 0, 50, List.of(), grows(1, "granite"));
        assertEquals(0, PatternScan.run(p, new Cells().set(0, 10, 0, "granite").build(), () -> true).matches().size());
    }

    /** The synthetic stand-ins below follow the starter guesses; they say nothing about the real structures. */
    @Test
    void starterKeyGuardianMatchesATowerAndNotACorleoneRoom() {
        PatternDef guardian = StarterPatterns.old().get(0);
        assertEquals(StarterPatterns.old().getFirst().name(), guardian.name());
        assertEquals(1, matches(guardian, tower()));
        assertEquals(0, matches(guardian, room()));
    }

    @Test
    void starterCorleoneMatchesALakefrontRoomAndNotATower() {
        PatternDef corleone = StarterPatterns.old().get(1);
        assertEquals(StarterPatterns.old().getLast().name(), corleone.name());
        assertEquals(1, matches(corleone, room()));
        assertEquals(0, matches(corleone, tower()));
    }

    private static Cells tower() {
        return new Cells().fill(0, 100, 0, 5, 112, 5, "polished_granite").fill(0, 113, 0, 5, 113, 5, "jungle_planks")
                .fill(6, 100, 0, 6, 110, 0, "vine");
    }

    private static Cells room() {
        return new Cells().fill(0, 100, 0, 9, 100, 9, "stone_bricks").fill(0, 101, 0, 9, 101, 0, "dark_oak_planks")
                .fill(10, 100, 0, 30, 100, 9, "water");
    }
}
