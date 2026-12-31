package com.nablzz.addons.safety;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class MoveWatchTest {
    private static final long T = 1_000_000, DUE = MoveWatch.HOLD_MS;
    private final MoveWatch w = new MoveWatch();

    private void moved(double blocks, double degrees, long now) {
        w.moved(blocks, degrees, now, 3, 10, 6);
    }

    @Test
    void reportsATeleportOnceAfterTheHold() {
        moved(12.2, 0, T);
        assertNull(w.takeMove(T + DUE - 1));
        assertEquals("the server moved you 12 blocks", w.takeMove(T + DUE));
        assertNull(w.takeMove(T + DUE));
        assertNull(w.takeTurn(T + DUE));
    }

    @Test
    void ignoresSmallMovesUnlessTheyRepeat() {
        for (int i = 0; i < 5; i++) moved(1, 0, T + i * 100);
        assertNull(w.takeMove(T + 5000));
        moved(1, 0, T + 600);
        assertNotNull(w.takeMove(T + 600 + DUE));
    }

    @Test
    void smallMovesFarApartDoNotAddUp() {
        for (int i = 0; i < 30; i++) moved(1, 0, T + i * 3000L);
        assertNull(w.takeMove(T + 1_000_000));
    }

    @Test
    void smallMovesCanBeSwitchedOffAndNoMoveIsNoCorrection() {
        for (int i = 0; i < 50; i++) w.moved(1, 0, T + i, 3, 10, 0);
        for (int i = 0; i < 50; i++) moved(0, 0, T + i);
        assertNull(w.takeMove(T + 5000));
    }

    @Test
    void expectedMovesAreIgnoredAndAShorterWindowDoesNotCutALongerOne() {
        w.ignoreUntil(T + 15_000);
        w.ignoreUntil(T + 500);
        moved(300, 90, T + 14_999);
        assertNull(w.takeMove(T + 20_000));
        assertNull(w.takeTurn(T + 20_000));
        moved(300, 90, T + 15_000);
        assertNotNull(w.takeMove(T + 20_000));
        assertNotNull(w.takeTurn(T + 20_000));
    }

    @Test
    void dyingExplainsTheTeleportBeforeAndAfterIt() {
        moved(80, 45, T);
        w.died(T + 300);
        moved(80, 45, T + 400);
        assertNull(w.takeMove(T + 9000));
        assertNull(w.takeTurn(T + 9000));
    }

    @Test
    void measuresTurnsAcrossTheWrap() {
        assertEquals(20, MoveWatch.turned(170, 0, -170, 0), 1e-3);
        assertEquals(20, MoveWatch.turned(370, 0, -10, 0), 1e-3);
        assertEquals(35, MoveWatch.turned(0, -5, 3, 30), 1e-3);
        assertEquals(0, MoveWatch.turned(725, 3, 5, 3), 1e-3);
    }
}
