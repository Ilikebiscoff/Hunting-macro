package com.nablzz.addons.flint.path.sim;

import com.nablzz.addons.flint.path.Controls;
import com.nablzz.addons.flint.path.Point;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Checks SimPlayer against measured vanilla values. If one of these fails, no other result of the harness counts. */
class PhysicsTest {
    private static final float EAST = -90;
    static final Controls IDLE = Controls.none(0), WALK = keys("w"), SPRINT = keys("w+"), SPRINT_JUMP = keys("w+j"), JUMP = keys("j"), SNEAK = keys("wn");

    /** w a s d, j jump, + sprint, n sneak. */
    static Controls keys(String k) {
        return new Controls(k.contains("w"), k.contains("s"), k.contains("a"), k.contains("d"), k.contains("j"), k.contains("+"), k.contains("n"), 0);
    }

    private static SimWorld floor() {
        SimWorld w = new SimWorld(0, 0, 0, 200, 30, 9, Kind.AIR);
        w.fill(0, 0, 0, 199, 0, 8, Kind.STONE);
        return w;
    }

    private static SimPlayer at(double x, double y, double z) {
        SimPlayer p = new SimPlayer(new Point(x, y, z), EAST);
        p.onGround = true;
        return p;
    }

    private static void run(SimPlayer p, SimBlocks w, Controls c, int ticks) {
        for (int i = 0; i < ticks; i++) p.tick(w, c);
    }

    /** Metres per second once up to speed. */
    private static double speed(SimWorld w, Controls c, double walkSpeed, int ticks) {
        SimPlayer p = at(3, 1, 4.5);
        p.walkSpeed = walkSpeed;
        run(p, w, c, 40);
        Point a = p.feet();
        run(p, w, c, ticks);
        return p.feet().flatDistance(a) / ticks * 20;
    }

    @Test
    void groundSpeeds() {
        assertEquals(4.317, speed(floor(), WALK, 0.1, 100), 0.002);
        assertEquals(5.612, speed(floor(), SPRINT, 0.1, 100), 0.002);
        assertEquals(1.295, speed(floor(), SNEAK, 0.1, 100), 0.002);
        assertEquals(2 * 4.317, speed(floor(), WALK, 0.2, 100), 0.004);
        // Two keys: 26.3 maps the diagonal to the corner of the key square, capped at 1 instead of 0.98.
        SimPlayer p = at(3, 1, 4.5);
        p.yaw = EAST - 45;
        run(p, floor(), keys("wd"), 40);
        Point a = p.feet();
        run(p, floor(), keys("wd"), 100);
        assertEquals(4.317 / 0.98, p.feet().flatDistance(a) / 5, 0.003);
        assertEquals(4.5, p.z, 0.01);
    }

    @Test
    void sprintJumpSpeed() {
        assertEquals(7.127, speed(floor(), SPRINT_JUMP, 0.1, 120), 0.05);
    }

    @Test
    void slowGround() {
        SimWorld sand = floor(), web = floor(), water = floor();
        sand.fill(0, 0, 0, 199, 0, 8, Kind.SOUL_SAND);
        assertEquals(2.508, speed(sand, WALK, 0.1, 100), 0.01);
        web.fill(0, 1, 0, 199, 2, 8, Kind.COBWEB);
        assertEquals(0.98 * 0.1 * 0.25 * 20, speed(web, WALK, 0.1, 100), 0.01);
        water.fill(0, 1, 0, 199, 2, 8, Kind.WATER);
        assertEquals(1.96, speed(water, WALK, 0.1, 60), 0.03);
    }

    @Test
    void jumpHeightAndTime() {
        SimPlayer p = at(3, 1, 4.5);
        double top = 0;
        int ticks = 0;
        do {
            p.tick(floor(), JUMP);
            top = Math.max(top, p.y);
            ticks++;
        } while (!p.onGround);
        assertEquals(1.2522, top - 1, 0.0002);
        assertEquals(12, ticks);
        assertEquals(1, p.y, 0);
    }

    @Test
    void fallsLikeVanilla() {
        SimWorld w = floor();
        SimPlayer p = new SimPlayer(new Point(3, 25, 4.5), EAST);
        double y = 25;
        for (int n = 1; n <= 20; n++) {
            p.tick(w, IDLE);
            // Speed after n ticks is 3.92 * (1 - 0.98^n); the first tick does not move yet.
            y -= n == 1 ? 0 : 3.92 * (1 - Math.pow(0.98, n - 1));
            assertEquals(y, p.y, 1e-4);
        }
        while (!p.onGround) p.tick(w, IDLE);
        assertEquals(24, p.landed, 1e-9);
    }

    @Test
    void stepsUpHalfABlockButNotAWhole() {
        SimWorld w = floor();
        w.fill(10, 1, 0, 199, 1, 8, Kind.SLAB);
        SimPlayer p = at(3, 1, 4.5);
        run(p, w, WALK, 60);
        assertEquals(1.5, p.y);
        assertTrue(p.x > 12);
        w.fill(10, 1, 0, 199, 1, 8, Kind.STONE);
        p = at(3, 1, 4.5);
        run(p, w, WALK, 60);
        assertEquals(1, p.y);
        assertEquals(9.7, p.x, 1e-6);
        assertTrue(p.collided);
        run(p, w, keys("wj"), 6);
        run(p, w, WALK, 20);
        assertEquals(2, p.y);
        assertTrue(p.x > 10);
    }

    @Test
    void stairsUpWithoutJumping() {
        SimWorld w = floor();
        for (int i = 0; i < 5; i++) {
            w.fill(10 + i, 1 + i, 0, 10 + i, 1 + i, 8, Kind.STAIR_E);
            w.fill(11 + i, 1, 0, 199, 1 + i, 8, Kind.STONE);
        }
        SimPlayer p = at(3, 1, 4.5);
        run(p, w, WALK, 90);
        assertEquals(6, p.y);
    }

    @Test
    void fencesCannotBeJumped() {
        SimWorld w = floor();
        w.fill(10, 1, 0, 10, 1, 8, Kind.FENCE);
        SimPlayer p = at(3, 1, 4.5);
        run(p, w, SPRINT_JUMP, 100);
        assertTrue(p.x < 10.375 - 0.29, "x " + p.x);
    }

    @Test
    void lowCeilingStopsJump() {
        SimWorld w = floor();
        w.fill(0, 3, 0, 199, 3, 8, Kind.STONE);
        SimPlayer p = at(3, 1, 4.5);
        double top = 1;
        for (int i = 0; i < 20; i++) {
            p.tick(w, JUMP);
            top = Math.max(top, p.y);
        }
        assertEquals(1.2, top, 1e-6);
    }

    /** Known limits: a running jump clears 4 blocks of air but not 5, a walking one 2 but not 4. */
    @Test
    void jumpsOverGaps() {
        assertTrue(clears(4, SPRINT, SPRINT_JUMP));
        assertFalse(clears(5, SPRINT, SPRINT_JUMP));
        assertTrue(clears(2, WALK, keys("wj")));
        assertFalse(clears(4, WALK, keys("wj")));
        // One block can even be walked over: still on the ground in the first tick past the edge, the step-up catches the far side.
        assertTrue(clears(1, WALK, WALK));
        assertFalse(clears(2, WALK, WALK));
    }

    private static boolean clears(int gap, Controls run, Controls jump) {
        SimWorld w = new SimWorld(0, 0, 0, 40, 12, 3, Kind.AIR);
        w.fill(0, 5, 0, 15, 5, 2, Kind.STONE);
        w.fill(16 + gap, 5, 0, 39, 5, 2, Kind.STONE);
        for (double from = 2; from < 2.4; from += 0.02) {
            SimPlayer p = at(from, 6, 1.5);
            while (p.x < 38 && p.y > 5.5) {
                // Jump on the last tick with ground under the box.
                p.tick(w, p.x + p.vx > 16.25 || !p.onGround ? jump : run);
            }
            if (p.y >= 6) return true;
        }
        return false;
    }

    @Test
    void sneakingStaysOnTheEdge() {
        SimWorld deep = new SimWorld(0, -10, 0, 60, 30, 9, Kind.AIR);
        deep.fill(0, 0, 0, 19, 0, 8, Kind.STONE);
        SimPlayer p = at(15, 1, 4.5);
        run(p, deep, SNEAK, 300);
        assertEquals(1, p.y);
        assertTrue(p.x > 20 && p.x < 20.3, "x " + p.x);
        run(p, deep, WALK, 20);
        assertTrue(p.y < 1);
    }

    @Test
    void sprintNeedsForwardAndStopsAtWalls() {
        SimWorld w = floor();
        SimPlayer p = at(3, 1, 4.5);
        run(p, w, keys("s+"), 3);
        assertFalse(p.sprinting);
        run(p, w, SPRINT, 1);
        assertTrue(p.sprinting);
        run(p, w, WALK, 5);
        assertTrue(p.sprinting, "keeps sprinting with only forward held");
        run(p, w, IDLE, 1);
        assertFalse(p.sprinting);
        w.fill(12, 1, 0, 12, 3, 8, Kind.STONE);
        run(p, w, SPRINT, 60);
        assertEquals(11.7, p.x, 1e-6);
        run(p, w, WALK, 2);
        assertFalse(p.sprinting);
    }

    @Test
    void lavaMagmaAndCactusHurt() {
        SimWorld w = floor();
        w.put(10, 0, 4, Kind.MAGMA);
        w.put(20, 1, 4, Kind.CACTUS);
        SimPlayer p = at(8, 1, 4.5);
        Kind hurt = null;
        while (p.x < 10.5) {
            p.tick(w, WALK);
            hurt = p.hurtBy(w);
        }
        assertEquals(Kind.MAGMA, hurt);
        run(p, w, WALK, 60);
        assertEquals(Kind.CACTUS, p.hurtBy(w));
        assertEquals(20.0625 - 0.3, p.x, 1e-6);
    }

    @Test
    void gravelFallsAndStacks() {
        SimWorld w = floor();
        w.fill(5, 5, 4, 5, 7, 4, Kind.GRAVEL);
        w.put(5, 4, 4, Kind.STONE);
        w.set(5, 4, 4, Kind.AIR);
        for (int i = 0; i < 60; i++) w.tick();
        assertTrue(w.settled());
        for (int y = 1; y <= 7; y++) assertEquals(y <= 3 ? Kind.GRAVEL : Kind.AIR, w.kind(5, y, 4), "y " + y);
    }

    @Test
    void pushedOutOfGravelThatLandsOnThePlayer() {
        SimWorld w = floor();
        SimPlayer p = at(5.6, 1, 4.5);
        w.put(5, 1, 4, Kind.GRAVEL);
        run(p, w, IDLE, 20);
        assertTrue(p.x >= 6.29, "x " + p.x);
    }
}
