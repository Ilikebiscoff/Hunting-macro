package dev.hollows.patterns.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hollows.patterns.core.OrderRecorder.Step;
import dev.hollows.patterns.core.Succession.Spot;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Exact columns, and the four that the mod comes with. */
class ColumnTest {
    private static final PatternDef SPIRAL = StarterPatterns.all().get(0);
    private static final PatternDef TOWER = StarterPatterns.all().get(1);
    private static final PatternDef DOCK = StarterPatterns.all().get(2);
    private static final PatternDef HOLE = StarterPatterns.all().get(3);

    /** A column that fits; steps where anything may stand are air. */
    private static List<String> built(PatternDef pattern) {
        List<String> blocks = new ArrayList<>();
        pattern.column().steps().forEach(step -> blocks.add(step.any() ? "minecraft:air" : step.blocks().getLast().replace("]", ",waterlogged=false]")));
        return blocks;
    }

    private static ColumnScan.Found scan(PatternDef pattern, int x, int base, int z, List<String> blocks) {
        ColumnScan.Finder finder = new ColumnScan.Finder(pattern.column(), pattern.minY(), pattern.maxY());
        ColumnDef.Step anchor = pattern.column().steps().get(pattern.column().anchor());
        for (int y = base; y < base + blocks.size(); y++) {
            if (anchor.fits(blocks.get(y - base))) {
                finder.check(x, y, z, at -> at < base || at >= base + blocks.size() ? "" : blocks.get(at - base));
            }
        }
        return finder.take();
    }

    private static List<String> with(List<String> blocks, int step, String block) {
        List<String> changed = new ArrayList<>(blocks);
        changed.set(step, block);
        return changed;
    }

    @Test
    void startersAreTheFourPublishedColumns() {
        assertEquals(List.of("Key Guardian - Spiral", "Key Guardian - Tower", "Corleone - Lakefront (Dock)", "Corleone - Hideout (Hole)"),
                StarterPatterns.all().stream().map(PatternDef::fullName).toList());
        assertEquals(List.of(11, 11, 28, 27), StarterPatterns.all().stream().map(pattern -> pattern.column().steps().size()).toList());
        assertEquals(List.of(11, 11, 28, 21), StarterPatterns.all().stream().map(pattern -> pattern.column().required()).toList());
        for (PatternDef pattern : StarterPatterns.all()) {
            assertTrue(!pattern.enabled() && pattern.isComplete() && pattern.isColumn() && pattern.column().note().equals(StarterPatterns.NOTE));
            assertTrue(pattern.isAreaOpen(List.of("Crystal Hollows")));
        }
        assertEquals(List.of("minecraft:glowstone"), SPIRAL.column().steps().get(SPIRAL.column().anchor()).blocks());
        assertEquals(List.of("minecraft:polished_granite"), TOWER.column().steps().get(TOWER.column().anchor()).blocks());
        assertEquals(List.of("minecraft:fire"), DOCK.column().steps().get(DOCK.column().anchor()).blocks());
        assertEquals(List.of("minecraft:polished_granite"), HOLE.column().steps().get(HOLE.column().anchor()).blocks());
        assertEquals("Steps 5-24: any", DOCK.column().describe().get(1));
    }

    @Test
    void eachColumnGivesItsWaypoint() {
        Map<PatternDef, Box> expected = Map.of(SPIRAL, new Box(500, 60, 300, 500, 60, 300), TOWER, new Box(500, 60, 300, 500, 60, 300),
                DOCK, new Box(523, 71, 317, 523, 71, 317), HOLE, new Box(482, 59, 329, 482, 59, 329));
        expected.forEach((pattern, box) -> {
            Match match = ColumnScan.result(pattern, List.of(scan(pattern, 500, 60, 300, built(pattern)))).matches().getFirst();
            assertEquals(box, match.box(), pattern.name());
            long named = pattern.column().steps().stream().filter(step -> !step.any()).count();
            assertEquals(named, match.order().size());
            assertEquals(new Spot(500, 60, 300), match.order().getFirst());
        });
    }

    @Test
    void nearMissesDoNotMatch() {
        for (PatternDef pattern : StarterPatterns.all()) {
            for (int i = 0; i < pattern.column().required(); i++) {
                List<String> wrong = with(built(pattern), i, "minecraft:bedrock");
                assertEquals(pattern.column().steps().get(i).any() ? 1 : 0, scan(pattern, 500, 60, 300, wrong).hits().size(), pattern.name() + " step " + i);
            }
        }
        List<String> tower = built(TOWER);
        assertEquals(0, scan(TOWER, 500, 60, 300, with(tower, 4, "minecraft:jungle_slab[type=bottom,waterlogged=false]")).hits().size());
        assertEquals(1, scan(TOWER, 500, 60, 300, with(tower, 4, "minecraft:jungle_slab[type=top,waterlogged=true]")).hits().size());
        assertEquals(0, scan(TOWER, 500, 60, 300, tower.subList(0, 3)).hits().size(), "the short form other mods use is not enough");
        assertEquals(0, scan(HOLE, 500, 60, 300, with(built(HOLE), 0, "minecraft:smooth_stone_slab[type=top,waterlogged=false]")).hits().size());
        PatternScan.Result result = ColumnScan.result(TOWER, List.of(scan(TOWER, 500, 60, 300, with(tower, 9, "minecraft:stone"))));
        assertEquals("7 of 8 steps fit at 500 60 300; step 10 is stone, not jungle_slab[type=top]", result.nearMisses().getFirst());
    }

    @Test
    void holeMayHaveSeventeenOrEighteenTerracotta() {
        List<String> eighteen = built(HOLE);
        List<String> seventeen = new ArrayList<>(eighteen);
        seventeen.remove(21);
        assertEquals(27, scan(HOLE, 500, 60, 300, eighteen).hits().getFirst().blocks().size());
        assertEquals(21, scan(HOLE, 500, 60, 300, seventeen).hits().getFirst().blocks().size());
        seventeen.remove(20);
        assertEquals(0, scan(HOLE, 500, 60, 300, seventeen).hits().size());
    }

    @Test
    void limitsAreThoseOfTheColumn() {
        for (int[] at : new int[][] {{202, 202, 1}, {576, 576, 1}, {577, 300, 0}, {300, 577, 0}, {201, 300, 0}}) {
            assertEquals(at[2], scan(SPIRAL, at[0], 60, at[1], built(SPIRAL)).hits().size());
        }
        assertEquals(0, scan(DOCK, 448, 60, 300, built(DOCK)).hits().size());
        assertEquals(1, scan(DOCK, 449, 60, 300, built(DOCK)).hits().size());
        assertEquals(1, scan(DOCK, 823, 60, 576, built(DOCK)).hits().size());
        assertEquals(1, scan(SPIRAL, 300, 31, 300, built(SPIRAL)).hits().size());
        assertEquals(0, scan(SPIRAL, 300, 30, 300, built(SPIRAL)).hits().size());
        assertEquals(1, scan(SPIRAL, 300, 178, 300, built(SPIRAL)).hits().size());
        assertEquals(0, scan(SPIRAL, 300, 179, 300, built(SPIRAL)).hits().size());
        assertEquals(List.of("Jungle", "Crystal Hollows"), SidebarText.gateLines(List.of("\u23E3 Jungle"), List.of()));
        assertEquals(List.of("Hub"), SidebarText.gateLines(List.of("\u23E3 Hub"), List.of()));
        assertEquals(List.of("Jungle", "Crystal Hollows"), SidebarText.gateLines(List.of("\u23E3 Jungle"), List.of("Area: Crystal Hollows")));
    }

    @Test
    void neighbouringColumnsAreOneStructure() {
        List<ColumnScan.Found> chunks = List.of(scan(DOCK, 540, 60, 300, built(DOCK)), scan(DOCK, 532, 60, 304, built(DOCK)), scan(DOCK, 700, 60, 300, built(DOCK)));
        List<Match> matches = ColumnScan.result(DOCK, chunks).matches();
        assertEquals(List.of(532 + 23, 700 + 23), matches.stream().map(match -> match.box().minX()).toList());

        // The same when the chunks arrive one after the other, and for a copy of the structure.
        MarkerBook book = new MarkerBook(() -> 5);
        assertEquals(MarkerBook.Outcome.ADDED, book.offer(ColumnScan.result(DOCK, chunks.subList(0, 1)).matches().getFirst(), 20));
        assertEquals(MarkerBook.Outcome.KNOWN, book.offer(ColumnScan.result(DOCK, chunks.subList(0, 2)).matches().getFirst(), 20));
        assertEquals(MarkerBook.Outcome.ADDED, book.offer(matches.getLast(), 20));
        PatternDef copy = DOCK.withName("Copy").withColumn(new ColumnDef(DOCK.column().steps(), 28, 0, 0, 0, 449, 823, 202, 576, ""));
        book.offer(ColumnScan.result(copy, chunks.subList(0, 1)).matches().getFirst(), 20);
        assertEquals(2, book.of(Set.of(DOCK.fullName(), copy.fullName())).size());
        MarkerBook restarted = new MarkerBook(() -> 5);
        book.enter("m1");
        restarted.load(book.takeUnsaved().orElseThrow());
        restarted.enter("m1");
        assertEquals(MarkerBook.Outcome.KNOWN, restarted.offer(matches.getFirst(), 20));
    }

    @Test
    void columnsAreSavedSharedAndProtectedFromUnknownBlocks() {
        PatternJson.Loaded loaded = PatternJson.read(PatternJson.write(Settings.DEFAULT, StarterPatterns.targets(), StarterPatterns.all()));
        assertEquals(List.of(), loaded.problems());
        assertEquals(StarterPatterns.all(), loaded.patterns());
        Set<String> known = new HashSet<>();
        StarterPatterns.all().forEach(pattern -> known.addAll(pattern.allBlocks()));
        assertFalse(known.stream().anyMatch(id -> id.contains("[")));
        ShareBundle bundle = new ShareBundle(StarterPatterns.all(), List.of(), Optional.empty(), StarterPatterns.targets());
        String code = ShareCodec.toCode(bundle);
        assertEquals(Optional.of(bundle), ShareCodec.readCode(code, known).bundle());
        assertTrue(ShareText.readable(bundle).contains(StarterPatterns.NOTE));
        known.remove("minecraft:glowstone");
        PatternDef broken = ShareCodec.readCode(code, known).bundle().orElseThrow().patterns().getFirst();
        assertFalse(broken.isComplete(), "a step without blocks must not become a wildcard");
        for (String column : List.of("3", "{}", "{\"steps\":[3,\"a b[\",\"\"]}", "{\"steps\":[\"any\"]}", "{\"steps\":\"x\"}")) {
            PatternJson.read("{\"version\":1,\"patterns\":[{\"name\":\"a\",\"groups\":[],\"column\":" + column + "}]}").patterns()
                    .forEach(pattern -> assertFalse(pattern.isComplete(), column));
        }
    }

    @Test
    void columnsCanBeEditedAndRecorded() {
        Set<String> known = new HashSet<>(Set.of("minecraft:gold_block", "minecraft:clay"));
        StarterPatterns.all().forEach(pattern -> known.addAll(pattern.allBlocks()));
        PatternForm form = new PatternForm(TOWER);
        assertEquals(TOWER, form.check(known, List.of()).pattern().orElseThrow());
        form.name = "My tower";
        assertEquals(StarterPatterns.NOTE, form.check(known, List.of()).pattern().orElseThrow().column().note());
        form.column.steps.set(2, "jungle_slab[type=bottom], jungle_slab[type=top,waterlogged=false]");
        form.column.offset = "1, -2 3";
        PatternDef edited = form.check(known, List.of()).pattern().orElseThrow();
        assertEquals("", edited.column().note(), "it is no longer the published list");
        assertEquals(List.of("minecraft:jungle_slab[type=bottom]", "minecraft:jungle_slab[type=top,waterlogged=false]"), edited.column().steps().get(2).blocks());
        assertEquals(-2, edited.column().offsetY());
        assertFalse(edited.sameRules(TOWER));
        for (String bad : List.of("", "nonsense", "jungle_slab[top]", "jungle_slab[type=top")) {
            form.column.steps.set(2, bad);
            assertTrue(form.check(known, List.of()).problems().getFirst().startsWith("Step 3"), bad);
        }

        PatternForm recorded = new PatternForm(TOWER);
        assertTrue(recorded.applyOrder(List.of(new Step(new Spot(5, 93, 9), List.of("minecraft:gold_block")),
                new Step(new Spot(5, 90, 9), List.of("minecraft:clay", "minecraft:gold_block")))));
        PatternDef column = recorded.check(known, List.of()).pattern().orElseThrow();
        assertEquals(List.of("clay, gold_block", "any", "any", "gold_block"), column.column().steps().stream().map(ColumnDef.Step::text).toList());
        assertTrue(column.column().allows(5, 9) && column.column().allows(500, 500));
        assertEquals(1, scan(column, 5, 90, 9, List.of("minecraft:clay", "minecraft:air", "minecraft:air", "minecraft:gold_block")).hits().size());

        PatternForm sideways = new PatternForm(TOWER);
        sideways.applyOrder(List.of(new Step(new Spot(0, 90, 0), List.of("minecraft:clay")), new Step(new Spot(1, 90, 0), List.of("minecraft:gold_block"))));
        PatternDef order = sideways.check(known, List.of()).pattern().orElseThrow();
        assertFalse(order.isColumn());
        assertEquals(List.of(1, 2), order.sequence());
        assertNotEquals(TOWER, order);
    }
}
