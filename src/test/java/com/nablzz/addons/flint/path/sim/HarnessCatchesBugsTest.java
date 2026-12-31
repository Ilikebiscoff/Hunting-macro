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
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Planners and steerings with one typical bug each. The harness has to name the right fault for every one. */
class HarnessCatchesBugsTest {
    private static final SimNav GOOD = SimNav.reference();

    private static void caught(Fault fault, SimNav nav, String map, double speed, boolean busy) {
        SimRun r = SimRun.run(nav, Maps.ALL.get(map).get().with(speed, busy));
        assertTrue(r.has(fault), nav.name() + " on \"" + map + "\" should give " + fault + " but gave " + r.faults + "\n" + r.numbers() + "\n" + r.picture());
    }

    private static void planner(Fault fault, PathPlanner p, String map) {
        caught(fault, GOOD.with(p), map, 0.1, false);
    }

    private static void steering(Fault fault, Supplier<Steering> s, String map, double speed, boolean busy) {
        caught(fault, GOOD.with(s), map, speed, busy);
    }

    // Planners

    /** Changes the good answer. */
    private abstract static class Twist extends RefPlanner {
        abstract NavPath twist(NavPath p, PlanRequest q);

        @Override
        public PlanResult plan(PlanRequest q) {
            PlanResult r = super.plan(q);
            List<Stand> s = new ArrayList<>();
            for (Stand x : r.stands()) s.add(new Stand(x.feet(), targets(x, q), twist(x.path(), q), x.score()));
            return new PlanResult(s, r.toGoal() == null ? null : twist(r.toGoal(), q), r.complete(), r.stats());
        }

        List<Pos> targets(Stand s, PlanRequest q) {
            return s.targets();
        }
    }

    /** Draws a straight line to the end, through walls and over holes. */
    private static final class StraightLine extends Twist {
        @Override
        NavPath twist(NavPath p, PlanRequest q) {
            return new NavPath(List.of(p.points().get(0), p.end()), List.of(Move.WALK, Move.WALK), p.cost());
        }
    }

    /** Leaves out every second point, which cuts corners. */
    private static final class CutsCorners extends Twist {
        @Override
        NavPath twist(NavPath p, PlanRequest q) {
            List<Point> l = new ArrayList<>();
            List<Move> m = new ArrayList<>();
            for (int i = 0; i < p.points().size(); i++)
                if (i % 4 == 0 || i == p.points().size() - 1) {
                    l.add(p.points().get(i));
                    m.add(p.moves().get(i));
                }
            return new NavPath(l, m, p.cost());
        }
    }

    /** Calls every move a walk. */
    private static final class NoLabels extends Twist {
        @Override
        NavPath twist(NavPath p, PlanRequest q) {
            return new NavPath(p.points(), p.points().stream().map(x -> Move.WALK).toList(), p.cost());
        }
    }

    /** Goes there, back and there again. */
    private static final class Detour extends Twist {
        @Override
        NavPath twist(NavPath p, PlanRequest q) {
            List<Point> l = new ArrayList<>(p.points());
            List<Point> back = new ArrayList<>(p.points().reversed());
            l.addAll(back);
            l.addAll(p.points());
            return new NavPath(l, l.stream().map(x -> Move.WALK).toList(), p.cost());
        }
    }

    /** Promises gravel that is out of reach or behind other blocks. */
    private static final class Liar extends Twist {
        @Override
        NavPath twist(NavPath p, PlanRequest q) {
            return p;
        }

        @Override
        List<Pos> targets(Stand s, PlanRequest q) {
            return q.gravel();
        }
    }

    private record Fixed(PlanResult result) implements PathPlanner {
        @Override
        public PlanResult plan(PlanRequest q) {
            return result;
        }
    }

    @Test
    void badPlanners() {
        planner(Fault.PATH_INVALID, new StraightLine(), "corners at speed");
        planner(Fault.PATH_INVALID, new StraightLine(), "ledge beside a drop");
        planner(Fault.PATH_INVALID, new CutsCorners(), "one wide and two high");
        planner(Fault.PATH_INVALID, new CutsCorners(), "one wide bridge");
        planner(Fault.PATH_INVALID, new NoLabels(), "stairs of blocks");
        planner(Fault.PATH_INVALID, new NoLabels(), "drops of three");
        planner(Fault.PATH_TOO_LONG, new Detour(), "straight tunnel");
        planner(Fault.TARGET_UNSEEN, new Liar(), "mining in a hall");
        planner(Fault.MISSED_STAND, new Fixed(new PlanResult(List.of(), null, false, "")), "mining in a hall");
        planner(Fault.MISSED_GOAL, new Fixed(new PlanResult(List.of(), null, false, "")), "straight tunnel");
        planner(Fault.EXCEPTION, new Fixed(null), "straight tunnel");
        planner(Fault.EXCEPTION, q -> {
            throw new IllegalStateException("bug");
        }, "straight tunnel");
        // Ignores what hurts: straight over the magma, the lava and the water.
        for (String m : List.of("cactus and magma", "lava edge", "water channel")) planner(Fault.PATH_INVALID, new StraightLine(), m);
    }

    @Test
    void wrongAboutTheGoal() {
        planner(Fault.WRONG_COMPLETE, q -> {
            Point s = q.start();
            return new PlanResult(List.of(), new NavPath(List.of(s, s), List.of(Move.WALK, Move.WALK), 0), true, "");
        }, "straight tunnel");
    }

    // Steerings

    /** A naive follower of points, the base for the bugs. */
    private static class Naive implements Steering {
        NavPath path;
        int next;
        Status status = Status.IDLE;
        int tick;

        @Override
        public void follow(NavPath p) {
            path = p;
            next = 1;
            status = Status.MOVING;
        }

        /** How close to a point before going for the next. */
        double near() {
            return 0.4;
        }

        @Override
        public Controls tick(PlayerState p, NavGrid grid, List<Point> obstacles, boolean free, double limit) {
            tick++;
            if (path == null || status == Status.ARRIVED) return Controls.none(p.yaw());
            while (next < path.points().size() && path.points().get(next).flatDistance(p.feet()) < near()) next++;
            if (next >= path.points().size()) {
                status = Status.ARRIVED;
                return Controls.none(p.yaw());
            }
            Point t = path.points().get(next);
            return keys(p, Camera.yaw(t.x() - p.feet().x(), t.z() - p.feet().z()), t.y() > p.feet().y() + 0.6);
        }

        /** The one or two keys that fit the direction for the yaw the camera has. */
        Controls keys(PlayerState p, float want, boolean jump) {
            float d = Camera.wrap(want - p.yaw());
            int e = Math.floorMod(Math.round(d / 45), 8);
            boolean f = e <= 1 || e == 7, r = e >= 1 && e <= 3, b = e >= 3 && e <= 5, l = e >= 5;
            return new Controls(f, b, l, r, jump, f, false, want);
        }

        @Override
        public Status status() {
            return status;
        }

        @Override
        public Set<Pos> trouble() {
            return Set.of();
        }

        @Override
        public void reset() {
            path = null;
            status = Status.IDLE;
        }
    }

    /** Always holds W, wherever the camera looks. */
    private static final class IgnoresYaw extends Naive {
        @Override
        Controls keys(PlayerState p, float want, boolean jump) {
            return new Controls(true, false, false, false, jump, false, false, want);
        }
    }

    /** Looks far ahead and sprints straight at it. */
    private static final class WalksOffLedges extends Naive {
        @Override
        double near() {
            return 6;
        }
    }

    private static final class Oscillates extends Naive {
        @Override
        Controls keys(PlayerState p, float want, boolean jump) {
            Controls c = super.keys(p, want, jump);
            return new Controls(c.forward(), c.back(), tick % 2 == 0, tick % 2 == 1, jump, c.sprint(), false, want);
        }
    }

    private static final class ThrowsTheCamera extends Naive {
        @Override
        Controls keys(PlayerState p, float want, boolean jump) {
            Controls c = super.keys(p, want, jump);
            return new Controls(c.forward(), c.back(), c.left(), c.right(), jump, c.sprint(), false, tick % 6 == 0 ? Camera.wrap(want + 170) : want);
        }
    }

    private static final class SprintsBackwards extends Naive {
        @Override
        Controls keys(PlayerState p, float want, boolean jump) {
            Controls c = super.keys(p, want, jump);
            return new Controls(c.forward(), c.back(), c.left(), c.right(), jump, true, false, want);
        }
    }

    private static final class NeverMoves extends Naive {
        @Override
        Controls keys(PlayerState p, float want, boolean jump) {
            return Controls.none(want);
        }
    }

    private static final class NeverJumps extends Naive {
        @Override
        Controls keys(PlayerState p, float want, boolean jump) {
            return super.keys(p, want, false);
        }
    }

    private static final class ArrivesTooEarly extends Naive {
        @Override
        public Status status() {
            return tick > 30 && status == Status.MOVING ? Status.ARRIVED : status;
        }
    }

    /** Runs around the point instead of to it. */
    private static final class Circles extends Naive {
        @Override
        Controls keys(PlayerState p, float want, boolean jump) {
            return new Controls(true, false, false, false, false, false, false, Camera.wrap(p.yaw() + 60));
        }
    }

    /** On a new path it first goes back to where the plan was asked for, or further. */
    private static final class GoesBack extends Naive {
        Point from;

        @Override
        public void follow(NavPath p) {
            boolean newer = path != null;
            if (newer) from = path.points().get(Math.max(0, next - 6));
            super.follow(p);
        }

        @Override
        public Controls tick(PlayerState p, NavGrid grid, List<Point> obstacles, boolean free, double limit) {
            if (from != null && from.flatDistance(p.feet()) < 0.5) from = null;
            if (from == null) return super.tick(p, grid, obstacles, free, limit);
            return keys(p, Camera.yaw(from.x() - p.feet().x(), from.z() - p.feet().z()), false);
        }
    }

    @Test
    void badSteerings() {
        steering(Fault.STUCK, IgnoresYaw::new, "straight tunnel", 0.1, true);
        steering(Fault.FELL, WalksOffLedges::new, "ledge beside a drop", 0.2, false);
        steering(Fault.FELL, WalksOffLedges::new, "one wide bridge", 0.1, false);
        steering(Fault.HURT, IgnoresYaw::new, "lava edge", 0.2, true);
        steering(Fault.FLICKER, Oscillates::new, "straight tunnel", 0.1, false);
        steering(Fault.YAW_JUMP, ThrowsTheCamera::new, "straight tunnel", 0.1, false);
        steering(Fault.SPRINT_KEY, SprintsBackwards::new, "straight tunnel", 0.1, true);
        steering(Fault.STUCK, NeverMoves::new, "straight tunnel", 0.1, false);
        steering(Fault.STUCK, NeverJumps::new, "stairs of blocks", 0.1, false);
        steering(Fault.NOT_THERE, ArrivesTooEarly::new, "straight tunnel", 0.1, false);
        steering(Fault.CIRCLING, Circles::new, "mining in a hall", 0.1, false);
        steering(Fault.BACKWARDS, GoesBack::new, "path changes all the time", 0.1, false);
        steering(Fault.FLUID, IgnoresYaw::new, "water channel", 0.2, true);
    }

    /** The caves alone find them too, without a map made for the bug. */
    @Test
    void badOnesFailInCaves() throws Exception {
        List<SimNav> bad = List.of(GOOD.with(new StraightLine()), GOOD.with(new CutsCorners()), GOOD.with(new Liar()), GOOD.with(IgnoresYaw::new), GOOD.with(WalksOffLedges::new), GOOD.with(Oscillates::new));
        for (SimNav n : bad) {
            Batch.Summary s = Batch.run("bug " + n.name(), CaveRuns.cases(n, 1, 41, 5));
            assertTrue(s.hard() + s.style() > s.cases() / 5, n.name() + " got away with it: " + s.text());
        }
    }
}
