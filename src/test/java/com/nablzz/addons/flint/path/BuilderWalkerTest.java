package com.nablzz.addons.flint.path;

import com.nablzz.addons.flint.path.sim.Kind;
import com.nablzz.addons.flint.path.sim.SimBlocks;
import com.nablzz.addons.flint.path.sim.SimPlayer;
import com.nablzz.addons.flint.path.sim.SimWorld;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The walker's idea of the game's physics, and how it reacts when things change. */
class BuilderWalkerTest {
    private static final Point START = new Point(2.5, 5, 2.5);

    private static SimPlayer player(Point at, double speed) {
        SimPlayer p = new SimPlayer(at, -90);
        p.walkSpeed = speed;
        p.onGround = true;
        return p;
    }

    /** One tick with the camera following the walker at once. */
    private static Controls step(Steering s, SimPlayer p, SimBlocks real, NavGrid seen, double limit) {
        Controls c = s.tick(p.state(), seen, List.of(), true, limit);
        p.tick(real, c);
        p.yaw = c.wantYaw();
        return c;
    }

    @Test
    void bodyMovesLikeTheGame() {
        SimWorld w = BuilderPlannerTest.flat(24, 24);
        Random r = new Random(3);
        for (int i = 0; i < 150; i++) {
            int x = 1 + r.nextInt(22), z = 1 + r.nextInt(22);
            Kind k = new Kind[]{Kind.STONE, Kind.SLAB, Kind.STONE, Kind.COBWEB, Kind.AIR}[r.nextInt(5)];
            w.put(x, k == Kind.AIR ? 4 : 5, z, k);
        }
        SimBlocks g = w.snapshot();
        Terrain t = new Terrain(g);
        int wrong = 0, ticks = 0;
        for (int run = 0; run < 60; run++) {
            SimPlayer p = player(new Point(12.5, 7, 12.5), new double[]{0.1, 0.2, 0.4}[run % 3]);
            p.onGround = false;
            Body b = new Body();
            b.webs = true;
            b.set(p.state(), false);
            int dir = 0;
            boolean sprint = false;
            for (int i = 0; i < 200; i++, ticks++) {
                if (r.nextInt(8) == 0) dir = r.nextInt(9) - 1;
                if (r.nextInt(20) == 0) p.yaw = r.nextInt(360) - 180;
                boolean forward = dir == 0 || dir == 1 || dir == 7, jump = r.nextInt(12) == 0;
                sprint = forward && (sprint || r.nextInt(3) == 0);
                boolean caught = b.inWeb(t);
                b.set(p.state(), caught);
                p.tick(g, new Controls(forward, dir >= 3 && dir <= 5, dir >= 5, dir >= 1 && dir <= 3, jump, sprint, false, p.yaw));
                sprint = p.sprinting;
                double a = Math.toRadians(p.yaw + 45 * dir), y = Math.toRadians(p.yaw), push = Body.input(dir % 2 != 0, false);
                b.step(t, dir < 0 ? 0 : -push * Math.sin(a), dir < 0 ? 0 : push * Math.cos(a), sprint, false, jump,
                        sprint ? new double[]{-Math.sin(y), Math.cos(y)} : null, p.walkSpeed);
                if (p.feet().distance(new Point(b.x, b.y, b.z)) > 0.002) wrong++;
                b.set(p.state(), false);
            }
        }
        // speeds below 0.003 are cut to nothing in the game, and jumps wait ten ticks: small things left out on purpose
        assertTrue(wrong < ticks / 100, wrong + " of " + ticks + " ticks differ");
    }

    @Test
    void givesUpAtAnInvisibleWall() {
        SimWorld real = BuilderPlannerTest.flat(20, 5);
        SimBlocks seen = real.snapshot();
        real.fill(8, 5, 1, 8, 9, 3, Kind.STONE);
        Steering s = Nav.steering();
        s.follow(BuilderPlannerTest.walk(BuilderPlannerTest.flat(20, 5), START, new Point(17.5, 5, 2.5), Set.of(), List.of()));
        SimPlayer p = player(START, 0.1);
        int still = 0;
        for (int i = 0; i < 200 && s.status() != Steering.Status.STUCK; i++) {
            step(s, p, real.snapshot(), seen, 1);
            if (p.x > 7.6) still++;
        }
        assertEquals(Steering.Status.STUCK, s.status());
        assertTrue(still < 60, "took " + still + " ticks");
        assertTrue(s.trouble().contains(new Pos(8, 5, 2)), "trouble " + s.trouble());
        Controls c = s.tick(p.state(), seen, List.of(), true, 1);
        assertFalse(c.forward() || c.back() || c.left() || c.right());
    }

    @Test
    void asksForAPathWhenTheWayIsBlockedButNotForEver() {
        SimWorld w = BuilderPlannerTest.flat(20, 5);
        NavPath path = BuilderPlannerTest.walk(w, START, new Point(17.5, 5, 2.5), Set.of(), List.of());
        w.fill(9, 5, 1, 9, 6, 3, Kind.STONE);
        SimPlayer p = player(START, 0.2);
        Steering s = Nav.steering();
        s.follow(path);
        step(s, p, w.snapshot(), w.snapshot(), 1);
        assertEquals(Steering.Status.NEEDS_REPLAN, s.status());
        // a planner that insists gets its way, and the walker ends up stuck instead of asking again and again
        for (int i = 0; i < 200 && s.status() != Steering.Status.STUCK; i++) {
            if (s.status() == Steering.Status.NEEDS_REPLAN) s.follow(new NavPath(path.points(), path.moves(), path.cost()));
            step(s, p, w.snapshot(), w.snapshot(), 1);
        }
        assertEquals(Steering.Status.STUCK, s.status());
    }

    @Test
    void speedLimitScalesTheAverageWithoutFlicker() {
        SimWorld w = BuilderPlannerTest.flat(120, 5);
        SimBlocks g = w.snapshot();
        for (double limit : new double[]{0.3, 0.5, 0.7, 0.85}) {
            Steering s = Nav.steering();
            s.follow(BuilderPlannerTest.walk(w, START, new Point(117.5, 5, 2.5), Set.of(), List.of()));
            SimPlayer p = player(START, 0.2);
            Controls last = null;
            int changes = 0, ticks = 200;
            for (int i = 0; i < ticks; i++) {
                Controls c = step(s, p, g, g, limit);
                if (last != null && (last.forward() != c.forward() || last.sprint() != c.sprint())) changes++;
                last = c;
            }
            double share = (p.x - START.x()) / ticks / Body.topSpeed(0.2, true);
            assertEquals(limit, share, 0.08, "limit " + limit);
            assertTrue(changes < ticks / 5, changes + " key changes at limit " + limit);
        }
    }

    @Test
    void newerPathsDoNotSlowItDown() {
        SimWorld w = BuilderPlannerTest.flat(60, 9);
        SimBlocks g = w.snapshot();
        Point goal = new Point(57.5, 5, 6.5);
        Steering s = Nav.steering();
        SimPlayer p = player(START, 0.2);
        s.follow(BuilderPlannerTest.walk(w, START, goal, Set.of(), List.of()));
        NavPath coming = null;
        for (int i = 0; i < 70; i++) {
            // each plan arrives two ticks after its snapshot
            if (i % 5 == 0) coming = BuilderPlannerTest.walk(w, p.feet(), goal, Set.of(), List.of());
            if (i % 5 == 2) s.follow(coming);
            double before = p.x;
            step(s, p, g, g, 1);
            if (i > 12) assertTrue(p.x - before > 0.42, "slowed to " + (p.x - before) + " in tick " + i);
        }
    }

    @Test
    void letsGoOfTheKeysOnceArrived() {
        SimWorld w = BuilderPlannerTest.flat(20, 5);
        SimBlocks g = w.snapshot();
        for (double speed : new double[]{0.1, 0.2, 0.4}) {
            Steering s = Nav.steering();
            s.follow(BuilderPlannerTest.walk(w, START, new Point(12.5, 5, 2.5), Set.of(), List.of()));
            SimPlayer p = player(START, speed);
            for (int i = 0; i < 200 && s.status() != Steering.Status.ARRIVED; i++) step(s, p, g, g, 1);
            for (int i = 0; i < 20; i++) {
                Controls c = step(s, p, g, g, 1);
                assertFalse(c.forward() || c.back() || c.left() || c.right() || c.jump() || c.sneak());
                assertEquals(Steering.Status.ARRIVED, s.status());
            }
            assertTrue(p.feet().flatDistance(new Point(12.5, 5, 2.5)) < 0.5, "at " + p.feet());
        }
    }

    @Test
    void stepsUpBesideAPitWithoutFlyingOverIt() {
        // the path turns onto a ledge one block higher, with a hole four deep on the straight line to its far end
        SimWorld w = new SimWorld(0, 0, 0, 34, 14, 30, Kind.STONE);
        w.fill(30, 7, 18, 32, 10, 27, Kind.AIR);
        w.fill(29, 8, 10, 32, 10, 18, Kind.AIR);
        w.fill(30, 3, 16, 31, 10, 17, Kind.AIR);
        SimBlocks g = w.snapshot();
        Point from = new Point(31.5, 7, 26.5);
        NavPath path = BuilderPlannerTest.walk(w, from, new Point(29.5, 8, 11.5), Set.of(), List.of());
        for (double speed : new double[]{0.1, 0.2, 0.3, 0.4}) {
            for (float turn : new float[]{4, 8, 20, 90}) {
                Steering s = Nav.steering();
                s.follow(path);
                SimPlayer p = player(from, speed);
                p.yaw = 180;
                for (int i = 0; i < 300 && s.status() != Steering.Status.ARRIVED; i++) {
                    if (s.status() == Steering.Status.NEEDS_REPLAN) s.follow(BuilderPlannerTest.walk(w, p.feet(), path.end(), Set.of(), List.of()));
                    Controls c = s.tick(p.state(), g, List.of(), true, 1);
                    p.tick(g, c);
                    p.yaw += Math.clamp(c.wantYaw() - p.yaw - 360 * Math.round((c.wantYaw() - p.yaw) / 360), -turn, turn);
                    assertTrue(p.y > 6.9, "fell at " + p.feet() + ", speed " + speed + ", turn " + turn);
                }
                assertEquals(Steering.Status.ARRIVED, s.status(), "speed " + speed + ", turn " + turn);
            }
        }
    }
}
