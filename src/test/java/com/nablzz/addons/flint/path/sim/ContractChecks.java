package com.nablzz.addons.flint.path.sim;

import com.nablzz.addons.flint.path.Controls;
import com.nablzz.addons.flint.path.Move;
import com.nablzz.addons.flint.path.NavGrid;
import com.nablzz.addons.flint.path.NavPath;
import com.nablzz.addons.flint.path.PathPlanner;
import com.nablzz.addons.flint.path.PlanRequest;
import com.nablzz.addons.flint.path.PlanResult;
import com.nablzz.addons.flint.path.PlayerState;
import com.nablzz.addons.flint.path.Point;
import com.nablzz.addons.flint.path.Pos;
import com.nablzz.addons.flint.path.Stand;
import com.nablzz.addons.flint.path.Steering;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** What the interfaces promise, checked one by one. Run for the real planner and steering and for the reference. */
abstract class ContractChecks {
    private static final PlanRequest.Options D = PlanRequest.Options.DEFAULT;

    abstract SimNav nav();

    private static PlanRequest ask(SimBlocks g, Point start, List<Pos> gravel, Point goal, PlanRequest.Options o) {
        return new PlanRequest(g, start, gravel, goal, Set.of(), Set.of(), List.of(), o);
    }

    private static List<Pos> exposed(SimBlocks g, SimWorld w) {
        return w.gravel().stream().filter(p -> SimRun.exposed(g, p)).toList();
    }

    private static void fine(PlanRequest q, PlanResult r) {
        List<Fault.Found> f = PlanCheck.check(q, r, true);
        assertTrue(f.isEmpty(), f.toString());
    }

    // Planner

    @Test
    void sameRequestSameAnswer() {
        PathPlanner a = nav().planner();
        for (int seed = 5000; seed < 5030; seed++) {
            SimWorld w = Caves.make(seed);
            SimBlocks g = w.snapshot();
            PlanRequest q = ask(g, w.start, seed % 2 == 0 ? exposed(g, w) : List.of(), w.goal, D);
            PlanResult one = a.plan(q);
            SimWorld other = Caves.make(seed + 100);
            a.plan(ask(other.snapshot(), other.start, List.of(), other.goal, D));
            PlanResult two = a.plan(q), three = nav().planner().plan(q);
            for (PlanResult r : List.of(two, three)) {
                assertEquals(one.stands(), r.stands(), Fault.NOT_REPEATABLE + ", seed " + seed);
                assertEquals(one.toGoal(), r.toGoal(), Fault.NOT_REPEATABLE + ", seed " + seed);
                assertEquals(one.complete(), r.complete(), Fault.NOT_REPEATABLE + ", seed " + seed);
            }
        }
    }

    @Test
    void optionsAreKept() {
        for (int seed = 5200; seed < 5260; seed++) {
            SimWorld w = Caves.make(seed);
            SimBlocks g = w.snapshot();
            PlanRequest.Options o = new PlanRequest.Options(2.5 + seed % 3, seed % 4 * 100, seed % 5 == 0, 1 + seed % 3, 1 + seed % 4);
            for (List<Pos> gravel : List.of(exposed(g, w), List.<Pos>of())) {
                PlanRequest q = ask(g, w.start, gravel, w.goal, o);
                List<Fault.Found> f = PlanCheck.check(q, nav().planner().plan(q), true);
                assertTrue(f.isEmpty(), "seed " + seed + " " + o + " " + f);
            }
        }
    }

    @Test
    void noWayStaysNoWay() {
        SimWorld drops = Maps.ALL.get("drops of three").get().world, gap = Maps.ALL.get("gap jump").get().world;
        PlanResult r = nav().planner().plan(ask(drops.snapshot(), drops.start, List.of(), drops.goal, new PlanRequest.Options(4.2, 0, false, 1, 3)));
        assertFalse(r.complete(), "needs drops of three with maxDrop 1");
        r = nav().planner().plan(ask(gap.snapshot(), gap.start, List.of(), gap.goal, D));
        assertFalse(r.complete(), "needs a gap jump although they are off");
        PlanRequest q = ask(gap.snapshot(), gap.start, List.of(), gap.goal, new PlanRequest.Options(4.2, 0, true, 3, 3));
        r = nav().planner().plan(q);
        fine(q, r);
        assertTrue(r.complete());
        assertTrue(r.toGoal().moves().contains(Move.GAP));
    }

    @Test
    void goalFarAwayOrNowhere() {
        SimWorld w = Maps.loop();
        for (Point goal : List.of(new Point(1e6, 70, -1e6), new Point(28.5, 7, 28.5), new Point(48.5, 200, 28.5), new Point(-30, 7, 28))) {
            PlanRequest q = ask(w.snapshot(), w.start, List.of(), goal, D);
            PlanResult r = nav().planner().plan(q);
            fine(q, r);
            assertFalse(r.complete());
        }
    }

    @Test
    void keepsItsChoice() {
        // Two equal walls of gravel, left and right.
        SimWorld w = Maps.plan(4,
                "###################",
                "#g...............g#",
                "#g.......S.......g#",
                "#g...............g#",
                "###################");
        SimBlocks g = w.snapshot();
        List<Pos> gravel = exposed(g, w);
        PlanResult first = nav().planner().plan(ask(g, w.start, gravel, null, D));
        fine(ask(g, w.start, gravel, null, D), first);
        boolean left = first.stands().get(0).targets().get(0).x() < 9;
        for (double off : new double[]{0, 0.1, 0.3}) {
            // Pushed a little towards the other one.
            Point p = new Point(w.start.x() + (left ? off : -off), w.start.y(), w.start.z());
            PlanResult r = nav().planner().plan(new PlanRequest(g, p, gravel, null, new HashSet<>(first.stands().get(0).targets()), Set.of(), List.of(), D));
            assertEquals(left, r.stands().get(0).targets().get(0).x() < 9, "changed its mind when " + off + " away");
        }
    }

    @Test
    void staysAwayFromAvoidedCells() {
        SimWorld w = Maps.plan(4,
                "####################",
                "#..................#",
                "#..................#",
                "#S...............E.#",
                "#..................#",
                "#..................#",
                "####################");
        Set<Pos> avoid = new HashSet<>();
        for (int z = 2; z <= 5; z++) avoid.add(new Pos(9, Maps.FLOOR, z));
        PlanResult r = nav().planner().plan(new PlanRequest(w.snapshot(), w.start, List.of(), w.goal, Set.of(), avoid, List.of(), D));
        assertTrue(r.complete());
        List<Point> p = r.toGoal().points();
        for (int i = 1; i < p.size(); i++)
            for (double t = 0; t <= 1; t += 0.02) {
                Point a = p.get(i - 1), b = p.get(i);
                Pos c = new Point(a.x() + (b.x() - a.x()) * t, a.y(), a.z() + (b.z() - a.z()) * t).block();
                assertFalse(avoid.contains(c), "walks through " + c);
            }
    }

    @Test
    void garbageDoesNotBreakThePlanner() {
        SimWorld w = Maps.loop();
        SimBlocks g = w.snapshot();
        SimBlocks unknown = new SimWorld(0, 0, 0, 16, 16, 16, Kind.UNKNOWN).snapshot(), air = new SimWorld(0, 0, 0, 16, 16, 16, Kind.AIR).snapshot(), none = new SimWorld(0, 0, 0, 0, 0, 0, Kind.AIR).snapshot();
        List<Pos> odd = List.of(new Pos(900, 7, 900), new Pos(28, 7, 28), new Pos(48, 7, 28), new Pos(1, -5, 1), new Pos(28, 7, 28));
        List<Pos> many = w.gravel();
        PathPlanner p = nav().planner();
        for (SimBlocks grid : List.of(g, unknown, air, none))
            for (Point start : List.of(w.start, new Point(28.5, 7, 28.5), new Point(8.5, 8, 8.5), new Point(-400, 7, 3), new Point(48.5, 1e5, 28.5), new Point(8, 0, 8)))
                for (List<Pos> gravel : List.of(List.<Pos>of(), odd, many))
                    for (Point goal : new Point[]{null, w.goal, start}) {
                        PlanResult r = p.plan(ask(grid, start, gravel, goal, D));
                        assertNotNull(r);
                        assertNotNull(r.stands());
                        if (grid != g) assertTrue(r.stands().isEmpty(), "a stand in an empty world");
                        PlanRequest q = ask(grid, start, gravel, goal, D);
                        for (Fault.Found f : PlanCheck.check(q, r, false)) if (f.fault() != Fault.PATH_BROKEN_UP) fail("start " + start + " goal " + goal + ": " + f);
                    }
    }

    /** 95 of 100 plans on a snapshot of 96 x 48 x 96 take less than 50 ms once the code is warm. */
    @Test
    void planningIsFast() {
        SimBlocks[] g = new SimBlocks[3];
        List<List<Pos>> gravel = new ArrayList<>();
        List<Point> starts = new ArrayList<>();
        for (int i = 0; i < g.length; i++) {
            SimWorld w = big(9000 + i * 10);
            g[i] = w.snapshot();
            gravel.add(exposed(g[i], w));
            starts.add(w.start);
        }
        PathPlanner p = nav().planner();
        List<Double> ms = new ArrayList<>();
        for (int n = 0; n < 160; n++) {
            int i = n % g.length;
            Point goal = new Point(5 + n * 37 % 86, 5 + n * 11 % 38, 5 + n * 53 % 86);
            PlanRequest q = ask(g[i], starts.get(i), n % 2 == 0 ? gravel.get(i) : List.of(), goal, D);
            long t = System.nanoTime();
            PlanResult r = p.plan(q);
            if (n >= 60) ms.add((System.nanoTime() - t) / 1e6);
            assertNotNull(r);
        }
        String s = Batch.spread(ms);
        System.out.println(nav().name() + ", planning on 96x48x96 in ms: " + s);
        ms.sort(null);
        assertTrue(ms.get(94) < 50, Fault.SLOW_PLAN + ": " + s);
    }

    /** Eight caves next to and above each other, joined by shafts of stairs and tunnels. */
    private static SimWorld big(int seed) {
        SimWorld w = new SimWorld(0, 0, 0, 96, 48, 96, Kind.STONE);
        List<Point> c = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            SimWorld s = Caves.make(seed + i);
            int ox = 4 + (i & 1) * 46, oy = 2 + (i >> 2) * 22, oz = 4 + (i >> 1 & 1) * 46;
            for (int y = 0; y < s.sizeY; y++) for (int z = 0; z < s.sizeZ; z++) for (int x = 0; x < s.sizeX; x++) w.put(ox + x, oy + y, oz + z, s.kind(x, y, z));
            c.add(new Point(ox + s.start.x(), oy + s.start.y(), oz + s.start.z()));
        }
        for (int i = 1; i < 8; i++) {
            Point a = c.get(i - 1), b = c.get(i);
            int n = (int) (a.flatDistance(b) * 2);
            for (int k = 0; k <= n; k++) {
                int x = (int) (a.x() + (b.x() - a.x()) * k / n), y = (int) Math.round(a.y() + (b.y() - a.y()) * k / n), z = (int) (a.z() + (b.z() - a.z()) * k / n);
                w.fill(x, y, z, x + 1, y + 2, z + 1, Kind.AIR);
            }
        }
        w.start = c.get(0);
        return w;
    }

    // Steering

    @Test
    void steeringWithoutAPathStandsStill() {
        Steering s = nav().steering().get();
        SimBlocks g = Maps.loop().snapshot();
        PlayerState p = new SimPlayer(new Point(48.5, 7, 28.5), 30).state();
        assertEquals(Steering.Status.IDLE, s.status());
        assertNotNull(s.trouble());
        idle(s.tick(p, g, List.of(), true, 1));
        s.follow(new NavPath(List.of(p.feet(), new Point(48.5, 7, 33.5)), List.of(Move.WALK, Move.WALK), 5));
        Controls c = s.tick(p, g, List.of(), true, 1);
        assertTrue(Math.abs(Camera.wrap(c.wantYaw())) < 45, "should look along the path, looks at " + c.wantYaw());
        s.reset();
        assertEquals(Steering.Status.IDLE, s.status());
        idle(s.tick(p, g, List.of(), true, 1));
    }

    private static void idle(Controls c) {
        assertFalse(c.forward() || c.back() || c.left() || c.right() || c.jump(), "keys " + SimRun.keys(c));
    }

    @Test
    void everySteeringIsItsOwn() {
        assertNotSame(nav().steering().get(), nav().steering().get(), "steering() has to give a new object, the harness runs two players at once");
    }

    @Test
    void garbageDoesNotBreakTheSteering() {
        SimBlocks g = Maps.loop().snapshot(), unknown = new SimWorld(0, 0, 0, 4, 4, 4, Kind.UNKNOWN).snapshot();
        Point a = new Point(48.5, 7, 28.5);
        List<NavPath> paths = List.of(new NavPath(List.of(), List.of(), 0), new NavPath(List.of(a), List.of(Move.WALK), 0), new NavPath(List.of(a, a, a), List.of(Move.WALK, Move.WALK, Move.WALK), 0),
                new NavPath(List.of(new Point(500, 7, 500), new Point(501, 7, 500)), List.of(Move.WALK, Move.WALK), 1));
        for (NavPath path : paths)
            for (NavGrid grid : List.of(g, unknown))
                for (double limit : new double[]{0, 0.5, 1}) {
                    Steering s = nav().steering().get();
                    s.follow(path);
                    SimPlayer p = new SimPlayer(a, 0);
                    for (int t = 0; t < 30; t++) {
                        Controls c = s.tick(p.state(), grid, List.of(a), t % 2 == 0, limit);
                        assertNotNull(c);
                        assertTrue(Float.isFinite(c.wantYaw()));
                        assertNotNull(s.status());
                        assertNotNull(s.trouble());
                        p.tick(g, c);
                    }
                }
    }

    /** On a wide, round tunnel nothing asks for quick turns. */
    @Test
    void looksSmoothlyAlongASmoothPath() {
        for (double speed : CaveRuns.SPEEDS) {
            SimRun r = SimRun.run(nav(), Maps.ALL.get("loop tunnel").get().with(speed, false));
            assertTrue(r.ok(), r.faults + "\n" + r.picture());
            assertTrue(r.worstYawJump <= 35, "wantYaw changed by " + r.worstYawJump + " degrees in a tick at speed " + speed);
        }
    }

    /** The camera stays on one block the whole way: the right keys for every yaw. */
    @Test
    void walksWithTheCameraFixedAnywhere() {
        for (String map : List.of("straight tunnel", "corners over a drop"))
            for (int yaw = -180; yaw < 180; yaw += 15) {
                SimRun.Setup m = Maps.ALL.get(map).get();
                SimBlocks g = m.world.snapshot();
                PlanResult plan = nav().planner().plan(ask(g, m.start, List.of(), m.goal, D));
                Steering s = nav().steering().get();
                s.follow(plan.toGoal());
                SimPlayer p = new SimPlayer(m.start, yaw);
                p.onGround = true;
                int t = 0;
                while (s.status() != Steering.Status.ARRIVED && t++ < 700) {
                    p.tick(g, s.tick(p.state(), g, List.of(), false, 1));
                    assertTrue(p.y > Maps.FLOOR - 1, map + ", yaw " + yaw + ": fell at " + PathCheck.show(p.feet()));
                }
                assertTrue(p.feet().flatDistance(m.goal) < 1, map + ", yaw " + yaw + ": got to " + PathCheck.show(p.feet()) + ", " + s.status());
            }
    }

    @Test
    void speedLimitSlowsDown() {
        SimRun.Setup slow = Maps.ALL.get("straight tunnel").get(), full = Maps.ALL.get("straight tunnel").get();
        slow.speedLimit = 0.5;
        SimRun a = SimRun.run(nav(), slow), b = SimRun.run(nav(), full);
        assertTrue(a.ok() && b.ok(), a.faults + " " + b.faults);
        assertTrue(a.pace() < b.pace() * 0.85, "pace " + a.pace() + " with limit 0.5, " + b.pace() + " without");
    }
}
