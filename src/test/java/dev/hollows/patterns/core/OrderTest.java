package dev.hollows.patterns.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hollows.patterns.core.OrderRecorder.Outcome;
import dev.hollows.patterns.core.OrderRecorder.Step;
import dev.hollows.patterns.core.Succession.Spot;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Recording an order, putting it into a pattern, and finding it. */
class OrderTest {
    private static final String GOLD = "minecraft:gold_block";
    private static final String IRON = "minecraft:iron_block";
    private static final String CLAY = "minecraft:clay";
    private static final Set<String> KNOWN = Set.of(GOLD, IRON, CLAY, "minecraft:sand", "minecraft:granite");

    private static PatternDef recorded(PatternDef start, List<Step> steps) {
        PatternForm form = new PatternForm(start);
        assertTrue(form.applyOrder(steps));
        PatternForm.Checked checked = form.check(KNOWN, List.of());
        assertEquals(List.of(), checked.problems());
        return checked.pattern().orElseThrow();
    }

    /** Gold, iron or clay, gold: going up. */
    private static List<Step> column() {
        return List.of(new Step(new Spot(0, 50, 0), List.of(GOLD)), new Step(new Spot(0, 51, 0), List.of(IRON, CLAY)), new Step(new Spot(0, 52, 0), List.of(GOLD)));
    }

    private static List<Match> scan(PatternDef pattern, Cells cells) {
        return PatternScan.run(pattern, cells.build(), () -> false).matches();
    }

    @Test
    void recorderKeepsOrderRefusesRepeatsAndUndoesClickByClick() {
        OrderRecorder recorder = new OrderRecorder();
        assertEquals(Outcome.NO_STEP_YET, recorder.addAlternative(CLAY));
        assertFalse(recorder.undo());
        assertEquals(Outcome.ADDED, recorder.add(new Spot(0, 50, 0), GOLD));
        assertEquals(Outcome.ALREADY_PICKED, recorder.add(new Spot(0, 50, 0), GOLD));
        assertEquals(Outcome.ADDED, recorder.add(new Spot(0, 51, 3), IRON));
        assertEquals(Outcome.ALTERNATIVE_ADDED, recorder.addAlternative(CLAY));
        assertEquals(Outcome.ALREADY_ALTERNATIVE, recorder.addAlternative(IRON));
        assertEquals(Outcome.ADDED_TOO_FAR, recorder.add(new Spot(0, 51, 8), GOLD));
        assertEquals(3, recorder.steps().size());
        assertTrue(recorder.undo());
        assertEquals(List.of(new Step(new Spot(0, 50, 0), List.of(GOLD)), new Step(new Spot(0, 51, 3), List.of(IRON, CLAY))), recorder.steps());
        assertTrue(recorder.undo());
        assertEquals(List.of(IRON), recorder.steps().getLast().blocks());
        assertTrue(recorder.undo() && recorder.undo());
        assertEquals(List.of(), recorder.steps());
        assertFalse(recorder.undo());
        for (int i = 0; i < OrderRecorder.MAX_STEPS; i++) {
            assertEquals(Outcome.ADDED, recorder.add(new Spot(i, 0, 0), GOLD));
        }
        assertEquals(Outcome.FULL, recorder.add(new Spot(99, 0, 0), GOLD));
    }

    @Test
    void recordingBecomesTheOrderWithItsBlocksPerStep() {
        PatternDef pattern = recorded(PatternDef.blank("New"), column());
        assertEquals(List.of(1, 2, 1), pattern.sequence());
        assertEquals(List.of(List.of(GOLD), List.of(IRON, CLAY), List.of(GOLD)), pattern.steps());
        assertEquals(List.of(2, 1), pattern.groups().stream().map(BlockGroup::minCount).toList());
        assertEquals(0, pattern.gap());
        assertEquals(3, pattern.minBlocks());
        assertEquals("Order: 1 gold_block, 2 iron_block or clay, 3 gold_block", ShareText.order(pattern));
    }

    @Test
    void everyStepIsCheckedAndTheBlocksAreReportedInOrder() {
        PatternDef pattern = recorded(PatternDef.blank("New"), column());
        List<Match> matches = scan(pattern, new Cells().set(15, 60, 0, "gold_block").set(16, 60, 0, "clay").set(16, 60, 1, "gold_block"));
        assertEquals(1, matches.size());
        List<Spot> order = matches.getFirst().order();
        assertEquals(3, order.size());
        assertEquals(new Spot(16, 60, 0), order.get(1));
        assertEquals(Set.of(new Spot(15, 60, 0), new Spot(16, 60, 1)), Set.of(order.getFirst(), order.getLast()));
        assertEquals(0, scan(pattern, new Cells().set(0, 60, 0, "gold_block").set(1, 60, 0, "gold_block").set(2, 60, 0, "clay")).size());
        assertEquals(0, scan(pattern, new Cells().set(0, 60, 0, "gold_block").set(1, 60, 0, "sand").set(2, 60, 0, "gold_block")).size());
    }

    @Test
    void stepsTellBlocksOfOneGroupApart() {
        List<BlockGroup> groups = List.of(new BlockGroup(List.of(GOLD, IRON), 2, true));
        PatternDef any = new PatternDef("p", "", 0, true, groups, 0, List.of(), 1, 0, 50, 0, 200, "", List.of(1, 1));
        PatternDef strict = new PatternDef("p", "", 0, true, groups, 0, List.of(), 1, 0, 50, 0, 200, "", List.of(1, 1),
                List.of(List.of(GOLD), List.of(IRON)), true, "");
        Cells twoGold = new Cells().set(0, 60, 0, "gold_block").set(1, 60, 0, "gold_block");
        assertEquals(1, scan(any, twoGold).size(), "a sequence without steps works as before");
        assertEquals(0, scan(strict, twoGold).size());
        assertEquals(List.of(new Spot(5, 60, 0), new Spot(4, 60, 0)),
                scan(strict, new Cells().set(5, 60, 0, "gold_block").set(4, 60, 0, "iron_block")).getFirst().order());
        assertFalse(any.sameRules(strict));
        assertFalse(new PatternDef("p", "", 0, true, groups, 0, List.of(), 1, 0, 50, 0, 200, "", List.of(1, 1),
                List.of(List.of(GOLD), List.of(CLAY)), true, "").isComplete(), "a step without blocks can never match");
    }

    @Test
    void longestOrderWorks() {
        OrderRecorder recorder = new OrderRecorder();
        Cells cells = new Cells();
        for (int i = 0; i < OrderRecorder.MAX_STEPS; i++) {
            recorder.add(new Spot(i, 60, 0), i % 3 == 0 ? GOLD : i % 3 == 1 ? IRON : CLAY);
            cells.set(100, 60, i, i % 3 == 0 ? "gold_block" : i % 3 == 1 ? "iron_block" : "clay");
        }
        PatternDef pattern = recorded(PatternDef.blank("Long"), recorder.steps());
        assertEquals(IntStream.range(0, OrderRecorder.MAX_STEPS).mapToObj(i -> new Spot(100, 60, i)).toList(), scan(pattern, cells).getFirst().order());
        assertTimeoutPreemptively(Duration.ofSeconds(20), () -> scan(pattern, new Cells().fill(0, 10, 0, 63, 25, 63, "gold_block")));
    }

    @Test
    void manyDifferentStepsShareTheLastGroupAndStayStrict() {
        Set<String> known = Set.copyOf(IntStream.range(0, 20).mapToObj(i -> "minecraft:b" + i).toList());
        PatternForm form = new PatternForm(PatternDef.blank("Many"));
        assertTrue(form.applyOrder(IntStream.range(0, 20).mapToObj(i -> new Step(new Spot(i, 60, 0), List.of("minecraft:b" + i))).toList()));
        PatternDef pattern = form.check(known, List.of()).pattern().orElseThrow();
        assertEquals(PatternDef.MAX_GROUPS, pattern.groups().size());
        Cells right = new Cells();
        Cells swapped = new Cells();
        IntStream.range(0, 20).forEach(i -> {
            right.set(i, 60, 0, "b" + i);
            swapped.set(i, 60, 0, "b" + (i == 17 ? 18 : i == 18 ? 17 : i));
        });
        assertEquals(1, scan(pattern, right).size());
        assertEquals(0, scan(pattern, swapped).size());
    }

    @Test
    void recordingKeepsOtherGroupsButReplacesTheOldOrderAndGuesses() {
        PatternDef tower = new PatternDef("Tower", "", 0, true, List.of(new BlockGroup(List.of("minecraft:granite"), 40, true),
                new BlockGroup(List.of("minecraft:sand"), 1, true)), 1, List.of(), 60, 0, 20, 55, 90, "Jungle", List.of(2, 2));
        PatternDef changed = recorded(tower, column());
        assertEquals(List.of(List.of("minecraft:granite"), List.of(GOLD), List.of(IRON, CLAY)), changed.groups().stream().map(BlockGroup::blocks).toList());
        assertEquals(List.of(2, 3, 2), changed.sequence());
        assertEquals(60, changed.minBlocks());
        assertEquals(50, changed.minY());
        assertEquals(changed, recorded(changed, column()));

        PatternDef guess = recorded(StarterPatterns.old().getFirst(), column());
        assertEquals("Key Guardian tower", guess.name());
        assertEquals(2, guess.groups().size());
    }

    @Test
    void editingARecordedPattern() {
        PatternForm form = new PatternForm(recorded(PatternDef.blank("New"), column()));
        form.groups.getFirst().blocks = "sand";
        assertEquals(List.of("minecraft:sand"), form.check(KNOWN, List.of()).pattern().orElseThrow().steps().getFirst(), "a step that is the whole group follows it");
        form.sequence = "1, 2";
        assertEquals(List.of(), form.check(KNOWN, List.of()).pattern().orElseThrow().steps());
        PatternForm narrow = new PatternForm(new PatternDef("p", "", 0, true, List.of(new BlockGroup(List.of(GOLD, IRON), 2, true)), 0, List.of(), 1, 0,
                50, 0, 200, "", List.of(1, 1), List.of(List.of(GOLD), List.of(IRON)), true, ""));
        narrow.groups.getFirst().blocks = "gold_block";
        assertTrue(narrow.check(KNOWN, List.of()).problems().getFirst().startsWith("Order step 2"));
        narrow.sequence = "7, 1";
        assertFalse(narrow.check(KNOWN, List.of()).problems().isEmpty());
    }

    @Test
    void savedAndSharedOrdersComeBackAndBadOnesAreIgnored() {
        PatternDef pattern = recorded(PatternDef.blank("New"), column());
        PatternDef hidden = new PatternDef("Hidden", "", 0, false, pattern.groups(), 0, List.of(), 1, 0, 50, 0, 200, "", pattern.sequence(), pattern.steps(), false, "");
        List<PatternDef> both = List.of(pattern, hidden);
        assertEquals(both, PatternJson.read(PatternJson.write(Settings.DEFAULT, List.of(), both)).patterns());
        ShareBundle bundle = new ShareBundle(both, List.of(), java.util.Optional.empty());
        assertEquals(bundle, ShareCodec.readCode(ShareCodec.toCode(bundle), KNOWN).bundle().orElseThrow());
        for (String steps : List.of("3", "[1]", "[[\"gold_block\"]]", "[[],[],[],3]")) {
            PatternJson.Loaded loaded = PatternJson.read("{\"version\":1,\"patterns\":[{\"name\":\"a\",\"groups\":[{\"blocks\":[\"clay\"]}],\"sequence\":[1,1],\"steps\":"
                    + steps + "}]}");
            assertEquals(List.of(), loaded.patterns().getFirst().steps(), steps);
            assertTrue(loaded.patterns().getFirst().showOrder());
        }
        // Without clay the second step still has iron; without both, the pattern must not match anything.
        assertEquals(List.of(IRON), ShareCodec.readCode(ShareCodec.toCode(bundle), Set.of(GOLD, IRON)).bundle().orElseThrow().patterns().getFirst().steps().get(1));
        assertFalse(ShareCodec.readCode(ShareCodec.toCode(bundle), Set.of(GOLD)).bundle().orElseThrow().patterns().getFirst().isComplete());
    }

    @Test
    void highlightsAreTheNearestWholeOnesWithinTheLimits() {
        List<OrderChain> chains = Stream.of(30, 10, 20, 500).map(x -> new OrderChain(x, List.of(new Spot(x, 0, 0), new Spot(x + 1, 0, 0), new Spot(x + 2, 0, 0)))).toList();
        assertEquals(List.of(10, 20, 30), OrderChain.nearest(chains, 0, 0, 0, 64, 100).stream().map(OrderChain::color).toList());
        assertEquals(List.of(10, 20), OrderChain.nearest(chains, 0, 0, 0, 64, 8).stream().map(OrderChain::color).toList());
        assertEquals(List.of(10), OrderChain.nearest(chains, 0, 0, 0, 15, 100).stream().map(OrderChain::color).toList());
    }

    @Test
    void waypointsCarryTheOrderAlsoOverARestart() {
        PatternDef pattern = recorded(PatternDef.blank("New"), column());
        MarkerBook book = new MarkerBook(() -> 5);
        book.enter("m1");
        book.offer(new Match(pattern, new Box(0, 0, 0, 1, 1, 1), 3, java.util.Map.of()), 20);
        List<Spot> order = List.of(new Spot(0, 0, 0), new Spot(1, 0, 0), new Spot(1, 1, 0));
        assertEquals(MarkerBook.Outcome.KNOWN, book.offer(new Match(pattern, new Box(0, 0, 0, 1, 1, 1), 3, java.util.Map.of(), order), 20));
        MarkerBook restarted = new MarkerBook(() -> 6);
        String json = book.takeUnsaved().orElseThrow();
        assertTrue(restarted.load(json));
        restarted.enter("m1");
        assertEquals(order, restarted.all().getFirst().order());
        // Written by 1.3.0, or damaged.
        assertTrue(restarted.load(json.replaceAll("(?s)\"order\": \\[.*?\\]", "\"order\": [null]").replace("\"target\": \"\",", "")));
        restarted.enter("m2");
        restarted.enter("m1");
        assertEquals(List.of(), restarted.all().getFirst().order());
        assertEquals("", restarted.all().getFirst().target());
    }
}
