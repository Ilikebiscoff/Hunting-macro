package dev.hollows.patterns.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hollows.patterns.core.Succession.Spot;
import java.util.List;
import org.junit.jupiter.api.Test;

class SuccessionTest {
    private static final int X = 0;
    private static final int Y = 1;
    private static final String GRANITE = "minecraft:granite";
    private static final String POLISHED = "minecraft:polished_granite";
    private static final String PLANKS = "minecraft:jungle_planks";
    private final Succession succession = new Succession();

    private void pickThree() {
        succession.add(X, GRANITE, new Spot(0, 100, 0));
        succession.addAlternative(POLISHED, new Spot(5, 100, 5));
        succession.add(Y, PLANKS, new Spot(0, 101, 0));
        succession.add(X, GRANITE, new Spot(0, 102, 0));
    }

    @Test
    void picksBecomeGroupsByRoleAndAnOrder() {
        pickThree();
        assertEquals("X Y X", succession.order());
        PatternDef pattern = succession.toPattern(List.of("succession 1")).orElseThrow();
        assertEquals("Succession 2", pattern.name());
        assertFalse(pattern.enabled());
        assertEquals(List.of(new BlockGroup(List.of(GRANITE, POLISHED), 2, true), new BlockGroup(List.of(PLANKS), 1, true)), pattern.groups());
        assertEquals(List.of(1, 2, 1), pattern.sequence());
        assertEquals(0, pattern.gap());
        assertEquals(3, pattern.minBlocks());
    }

    @Test
    void createdPatternFindsTheAlternativesInOrderOnly() {
        pickThree();
        PatternDef pattern = succession.toPattern(List.of()).orElseThrow();
        assertEquals(1, matches(pattern, new Cells().set(50, 60, 50, "polished_granite").set(51, 60, 50, "jungle_planks").set(52, 60, 50, "granite")));
        assertEquals(0, matches(pattern, new Cells().set(50, 60, 50, "polished_granite").set(51, 60, 50, "granite").set(52, 60, 50, "jungle_planks")));
    }

    private static int matches(PatternDef pattern, Cells cells) {
        return PatternScan.run(pattern, cells.build(), () -> false).matches().size();
    }

    @Test
    void gapFollowsTheDistanceBetweenPicksUpToTheLimit() {
        succession.add(X, GRANITE, new Spot(0, 100, 0));
        succession.add(Y, PLANKS, new Spot(1, 101, 0));
        assertEquals(1, succession.toPattern(List.of()).orElseThrow().gap());
        succession.add(Y, PLANKS, new Spot(50, 101, 0));
        assertEquals(PatternDef.MAX_GAP, succession.toPattern(List.of()).orElseThrow().gap());
    }

    @Test
    void picksOutsideTheHollowsWidenTheYRange() {
        succession.add(X, GRANITE, new Spot(0, -60, 0));
        PatternDef pattern = succession.toPattern(List.of()).orElseThrow();
        assertEquals(-60, pattern.minY());
        assertEquals(188, pattern.maxY());
    }

    @Test
    void editing() {
        pickThree();
        succession.moveUp(1);
        assertEquals("Y X X", succession.order());
        succession.setRole(2, Y);
        assertEquals("Y X Y", succession.order());
        succession.mergeRole(Y);
        assertEquals("Y X", succession.order());
        assertEquals(List.of(PLANKS, GRANITE), succession.picks().getFirst().blocks());
        succession.mergeUp(1);
        assertEquals(List.of(PLANKS, GRANITE, POLISHED), succession.picks().getFirst().blocks());
        succession.mergeUp(0);
        succession.moveUp(0);
        assertEquals("Y", succession.order());
        succession.remove(0);
        assertTrue(succession.toPattern(List.of()).isEmpty());
        assertFalse(succession.addAlternative(GRANITE, new Spot(0, 0, 0)));
    }

    @Test
    void lengthIsLimited() {
        for (int i = 0; i < Succession.MAX_PICKS; i++) {
            assertTrue(succession.add(X, GRANITE, new Spot(i, 0, 0)));
        }
        assertFalse(succession.add(X, GRANITE, new Spot(0, 0, 0)));
        assertEquals(Succession.MAX_PICKS, succession.toPattern(List.of()).orElseThrow().sequence().size());
    }
}
