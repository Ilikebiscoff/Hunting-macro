package com.nablzz.addons.movement;

import com.nablzz.addons.movement.PathLine.P;
import com.nablzz.addons.mudworm.path.Cells;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** The geometry and the choices of the teleports, on small made-up worlds. */
class MovementTest {
    private static final int AIR = 7, STONE = 1 | 16 | 8, SLAB = 1 | 16 | 32, LAVA = 1 | 128 | 256, FENCE = 1 | 16 | 64, BUTTON = 1, FIRE = 1 | 4 | 256;

    /** Flat ground with its top at y = 64, plus single blocks. */
    private static final class World implements Cells {
        final Map<String, Integer> blocks = new HashMap<>();

        World put(int x, int y, int z, int f) {
            blocks.put(x + " " + y + " " + z, f);
            return this;
        }

        @Override
        public short at(int x, int y, int z) {
            return (short) (int) blocks.getOrDefault(x + " " + y + " " + z, y < 64 ? STONE : AIR);
        }
    }

    private static final P START = new P(0.5, 64, 0.5);
    private static final float EAST = -90f; // +x

    private static InstantSim.Landing east(Cells w) {
        return InstantSim.run(w, START, EAST, 0, 8);
    }

    private static PathLine line(double... xz) {
        List<P> l = new ArrayList<>();
        for (int i = 0; i < xz.length; i += 2) l.add(new P(xz[i], 64, xz[i + 1]));
        return new PathLine(START, l);
    }

    @Test
    void levelJumpIsEightBlocksAndLandsInTheMiddle() {
        assertEquals(new P(8.5, 64, 0.5), east(new World()).feet());
    }

    @Test
    void tunersAddRangeUpToFour() {
        assertEquals(8, InstantSim.range(0));
        assertEquals(12, InstantSim.range(9));
        assertEquals(new P(12.5, 64, 0.5), InstantSim.run(new World(), START, EAST, 0, 12).feet());
    }

    @Test
    void directionsMatchMinecraft() {
        assertEquals(8.5, InstantSim.run(new World(), START, 0, 0, 8).feet().z());
        assertEquals(-7.5, InstantSim.run(new World(), START, 180, 0, 8).feet().z());
        assertEquals(-7.5, InstantSim.run(new World(), START, 90, 0, 8).feet().x());
    }

    @Test
    void stopsBeforeAWall() {
        assertEquals(4.5, east(new World().put(5, 65, 0, STONE)).feet().x());
        assertEquals(4.5, east(new World().put(5, 66, 0, STONE)).feet().x());
        assertNull(east(new World().put(1, 65, 0, STONE)));
    }

    @Test
    void refusesDangerOnTheWay() {
        assertNull(east(new World().put(4, 63, 0, LAVA)));
        assertNull(east(new World().put(4, 65, 0, FIRE)));
        assertNull(east(new World().put(9, 64, 0, FIRE)));
        assertNull(east(new World().put(4, 65, 0, BUTTON)));
        assertNull(east(new World().put(4, 64, 0, FENCE)));
        World hole = new World();
        for (int y = 63; y > 50; y--) hole.put(6, y, 0, AIR);
        assertNull(east(hole));
        assertNull(InstantSim.run((x, y, z) -> (short) 0, START, EAST, 0, 8));
    }

    @Test
    void smallDropAndSlabAreFine() {
        World w = new World();
        for (int x = 6; x < 12; x++) w.put(x, 63, 0, AIR).put(x, 62, 0, AIR);
        assertEquals(62, east(w).feet().y());
        for (int x = 6; x < 12; x++) w.put(x, 61, 0, AIR);
        assertEquals(61, east(w).feet().y());
        for (int x = 6; x < 12; x++) w.put(x, 60, 0, AIR);
        assertNull(east(w)); // 4 blocks
        assertEquals(64.5, east(new World().put(8, 64, 0, SLAB)).feet().y());
    }

    @Test
    void pathGain() {
        PathLine l = line(10.5, 0.5, 10.5, 20.5);
        assertEquals(30, l.total(), 1e-6);
        assertEquals(8, l.gain(new P(8.5, 64, 0.5)), 1e-6);
        assertEquals(-1, l.gain(new P(5.5, 64, 9.5)));
        assertEquals(-1, l.gain(new P(8.5, 60, 0.5)));
        assertTrue(l.gain(new P(9.5, 64, 5.5)) > 12);
    }

    @Test
    void sparsePathsAreFilledAndLongOnesCut() {
        PathLine l = line(40.5, 0.5);
        for (int i = 1; i < l.size(); i++) assertTrue(l.at(i).dist(l.at(i - 1)) <= 1 + 1e-9);
        assertTrue(l.complete);
        assertEquals(40.5, l.goal().x(), 1e-9);
        PathLine far = line(1000.5, 0.5);
        assertFalse(far.complete);
        assertEquals(160, far.total(), 1e-6);
        PathLine none = line();
        assertEquals(0, none.total());
    }

    @Test
    void neverPastTheGoal() {
        PathLine l = line(7.5, 0.5);
        assertTrue(l.pastGoal(START, new P(8.5, 64, 0.5)));
        assertFalse(l.pastGoal(START, new P(7.5, 64, 0.5)));
        assertFalse(l.pastGoal(START, new P(5.5, 64, 0.5)));
        assertFalse(line(1000, 0.5).pastGoal(START, new P(200, 64, 0.5)));
    }

    @Test
    void mixPicksTheFastest() {
        assertEquals(MoveMode.ETHERWARP, Choice.pick(MoveMode.MIX, 40, 8, 5.6, 0, 0, 500));
        assertEquals(MoveMode.INSTANT, Choice.pick(MoveMode.MIX, 0, 8, 5.6, 0, 0, 500));
        assertEquals(MoveMode.INSTANT, Choice.pick(MoveMode.MIX, 9, 8, 5.6, 0, 0, 500));
        assertEquals(MoveMode.WALK, Choice.pick(MoveMode.MIX, 0, 8, 20, 0, 0, 500)); // fast on foot
        assertEquals(MoveMode.WALK, Choice.pick(MoveMode.MIX, 0, 8, 5.6, 0, 180, 100)); // long turn
        assertEquals(MoveMode.WALK, Choice.pick(MoveMode.MIX, 0, 0, 5.6, 0, 0, 500));
    }

    @Test
    void singleModesOnlyUseTheirOwnTeleport() {
        assertEquals(MoveMode.WALK, Choice.pick(MoveMode.WALK, 40, 8, 5.6, 0, 0, 500));
        assertEquals(MoveMode.ETHERWARP, Choice.pick(MoveMode.ETHERWARP, 10, 8, 20, 180, 0, 100));
        assertEquals(MoveMode.WALK, Choice.pick(MoveMode.ETHERWARP, 3, 8, 5.6, 0, 0, 500));
        assertEquals(MoveMode.INSTANT, Choice.pick(MoveMode.INSTANT, 40, 8, 20, 0, 0, 500));
        assertEquals(MoveMode.WALK, Choice.pick(MoveMode.INSTANT, 40, 3, 5.6, 0, 0, 500));
    }

    @Test
    void turnIsCappedAndTakesTheShortWay() {
        float[] a = Choice.turn(170, 0, -170, 0, 5);
        assertEquals(175, a[0], 1e-3);
        a = Choice.turn(175, 0, -170, 10, 90);
        assertEquals(190, a[0], 1e-3);
        assertEquals(10, a[1], 1e-3);
        assertEquals(20, Choice.angle(350, 0, 10, 0), 1e-3);
        a = Choice.turn(0, 0, 30, 40, 5);
        assertEquals(5, Math.hypot(a[0], a[1]), 1e-3);
    }

    @Test
    void readsTheServersAnswers() {
        assertEquals('m', Choice.read("\u00a7c\u00a7lNOT ENOUGH MANA", true));
        assertEquals('m', Choice.read("\u00a7c1,200/1,200\u2764   \u00a7c\u00a7lNOT ENOUGH MANA", true));
        assertEquals('m', Choice.read("\u00a7cYou do not have enough mana to do this!", false));
        assertEquals('b', Choice.read("\u00a7cThere are blocks in the way!", false));
        assertEquals(' ', Choice.read("[123] Someone: not enough mana", false));
        assertEquals(' ', Choice.read("Someone: There are blocks in the way!", false));
        assertEquals(' ', Choice.read(null, true));
    }
}
