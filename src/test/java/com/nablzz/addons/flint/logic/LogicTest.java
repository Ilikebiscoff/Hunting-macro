package com.nablzz.addons.flint.logic;

import com.nablzz.addons.flint.path.Pos;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class LogicTest {
    private static final LobbyRules.Settings SWAP = new LobbyRules.Settings(false, true, 150, true, 2, true);
    private static final LobbyRules.Settings STAY = new LobbyRules.Settings(true, true, 150, true, 2, true);

    private static Set<Pos> cube(int n) {
        Set<Pos> s = new HashSet<>();
        for (int x = 0; x < n; x++) for (int y = 0; y < n; y++) for (int z = 0; z < n; z++) s.add(new Pos(x, y, z));
        return s;
    }

    private static LobbyRules.Seen seen(int flint, int players, String listed) {
        return new LobbyRules.Seen(flint, players, listed);
    }

    /** The reason after the same reading has lasted for {@code ms}. */
    private static LobbyRules.Reason after(LobbyRules.Settings s, LobbyRules.Seen v, long ms) {
        LobbyRules r = new LobbyRules();
        LobbyRules.Leave l = null;
        for (long t = 0; t <= ms && l == null; t += 50) l = r.check(s, v, t);
        return l == null ? null : l.reason();
    }

    @Test
    void spreadTakesTouchingBlocksFirst() {
        Set<Pos> g = cube(5);
        Pos mid = new Pos(2, 2, 2);
        assertEquals(0, Spread.expected(mid, 99, g::contains, 0, false).size());
        Set<Pos> six = Spread.expected(mid, 650, g::contains, 0, false);
        assertEquals(6, six.size());
        for (Pos p : six) assertEquals(1, Math.abs(p.x() - 2) + Math.abs(p.y() - 2) + Math.abs(p.z() - 2));
        assertEquals(12, Spread.expected(mid, 1200, g::contains, 0, false).size());
        assertEquals(4.8, Spread.blocksPerBreak(380), 1e-9);
    }

    @Test
    void spreadLeavesTheFloorUnlessLookingDown() {
        Set<Pos> g = Set.of(new Pos(0, 0, 0), new Pos(0, -1, 0));
        assertTrue(Spread.expected(new Pos(0, 0, 0), 300, g::contains, 0, false).isEmpty());
        assertEquals(1, Spread.expected(new Pos(0, 0, 0), 300, g::contains, 0, true).size());
    }

    @Test
    void targetPrefersClustersOnlyWithSpread() {
        var lone = new TargetScore.Candidate(5, 3, 0, 0, false);
        var cluster = new TargetScore.Candidate(25, 3, 0, 5, false);
        for (boolean quick : new boolean[]{false, true}) {
            assertTrue(TargetScore.score(lone, 0, quick) > TargetScore.score(cluster, 0, quick));
            assertTrue(TargetScore.score(cluster, 380, quick) > TargetScore.score(lone, 380, quick));
        }
    }

    @Test
    void targetPrefersTopOfColumnAndNotTheGround() {
        var top = new TargetScore.Candidate(10, 3, 0, 1, false);
        var low = new TargetScore.Candidate(10, 3, 2, 1, false);
        var ground = new TargetScore.Candidate(2, 2, 0, 5, true);
        for (boolean quick : new boolean[]{false, true}) for (double s : new double[]{0, 100, 600}) {
            assertTrue(TargetScore.score(top, s, quick) > TargetScore.score(low, s, quick));
            assertTrue(TargetScore.score(top, s, quick) > TargetScore.score(ground, s, quick) || s > 200);
        }
    }

    @Test
    void lobbyRulesInSwapMode() {
        assertNull(after(SWAP, seen(150, 2, null), 60_000));
        assertEquals(LobbyRules.Reason.LOW_FLINT, after(SWAP, seen(149, 0, null), 4000));
        assertNull(after(SWAP, seen(149, 0, null), 2000));
        assertNull(after(SWAP, seen(-1, 0, null), 60_000), "still counting");
        assertEquals(LobbyRules.Reason.PLAYERS, after(SWAP, seen(900, 3, null), 6000));
        assertNull(after(SWAP, seen(900, 3, null), 4000));
        assertEquals(LobbyRules.Reason.AVOIDED, after(SWAP, seen(900, 0, "Eve"), 0));
    }

    @Test
    void stayModeIgnoresOnlyTheFlint() {
        assertNull(after(STAY, seen(0, 0, null), 60_000));
        assertEquals(LobbyRules.Reason.PLAYERS, after(STAY, seen(0, 3, null), 6000));
        assertEquals(LobbyRules.Reason.AVOIDED, after(STAY, seen(0, 0, "Eve"), 0));
    }

    @Test
    void switchedOffRulesNeverFire() {
        var off = new LobbyRules.Settings(false, false, 150, false, 2, false);
        assertNull(after(off, seen(0, 50, "Eve"), 60_000));
    }

    @Test
    void crowdMustLast() {
        LobbyRules r = new LobbyRules();
        for (long t = 0; t < 60_000; t += 1000) assertNull(r.check(SWAP, seen(900, t % 4000 == 0 ? 1 : 5, null), t));
    }

    @Test
    void angles() {
        assertEquals(0, TargetScore.angle(0, 0, 1, 0, 0, 5), 1e-6);
        assertEquals(90, TargetScore.angle(0, 0, 1, 3, 0, 0), 1e-6);
    }

    @Test
    void statMenu() {
        Map<StatText.Stat, Double> m = StatText.parse(List.of("§7Mining Stats", "  §e▚ Mining Spread §f380",
                "§6☘ Mining Fortune §f1,234.5", "§6⸕ Mining Speed §f2,100", "§f✦ Speed §f400",
                "§7Every 100 Mining Spread breaks a block", "§7Speed Boost 5"));
        assertEquals(380, m.get(StatText.Stat.SPREAD));
        assertEquals(1234.5, m.get(StatText.Stat.FORTUNE));
        assertEquals(400, m.get(StatText.Stat.SPEED));
        assertTrue(StatText.parse(List.of("Mining Speed 300", "Grants +50 Mining Spread", "Speed Boost: 30s")).isEmpty());
        assertEquals(0, StatText.parse(List.of("Mining Spread: 0")).get(StatText.Stat.SPREAD));
    }

    @Test
    void places() {
        assertEquals(Place.LIMBO, Place.of("", null, ""));
        assertEquals(Place.LOBBY, Place.of("HYPIXEL", List.of("Rank: VIP"), ""));
        assertEquals(Place.MINES, Place.of("SKYBLOCK", List.of(" ⏣ Gravel Mines"), "Spider's Den"));
        assertEquals(Place.DEN, Place.of("SKYBLOCK CO-OP", List.of(" ⏣ Spider's Den"), ""));
        assertEquals(Place.DEN, Place.of("SKYBLOCK", List.of(" ⏣ Graveyard Top"), "Spider's Den"));
        assertEquals(Place.ISLAND, Place.of("SKYBLOCK", List.of(" ⏣ Your Island"), "Private Island"));
        assertEquals(Place.ELSEWHERE, Place.of("SKYBLOCK", List.of(" ⏣ Village"), "Hub"));
    }
}
