package com.nablzz.addons.flint.path.sim;

import com.nablzz.addons.flint.path.NavPath;
import com.nablzz.addons.flint.path.PlanRequest;
import com.nablzz.addons.flint.path.PlanResult;
import com.nablzz.addons.flint.path.Point;
import com.nablzz.addons.flint.path.Pos;
import com.nablzz.addons.flint.path.Stand;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Checks one answer of the planner against the oracle. The grid of the request has to be a {@link SimBlocks}. */
public final class PlanCheck {
    private PlanCheck() {}

    /** Plans, and reports an exception as a fault instead of throwing it. */
    public static PlanResult plan(SimNav nav, PlanRequest q, List<Fault.Found> out) {
        try {
            PlanResult r = nav.planner().plan(q);
            if (r == null) out.add(new Fault.Found(Fault.EXCEPTION, -1, "plan() returned null"));
            return r;
        } catch (RuntimeException | StackOverflowError e) {
            StackTraceElement[] t = e.getStackTrace();
            out.add(new Fault.Found(Fault.EXCEPTION, -1, e + (t.length > 0 ? " at " + t[0] : "")));
            return null;
        }
    }

    /** @param full also compare with the oracle about what was missed; without it only what was returned is checked */
    public static List<Fault.Found> check(PlanRequest q, PlanResult r, boolean full) {
        List<Fault.Found> out = new ArrayList<>();
        SimBlocks g = (SimBlocks) q.grid();
        int drop = q.options().maxDrop();
        boolean startOk = g.free(q.start().x() - 0.29, q.start().y() + 0.01, q.start().z() - 0.29, q.start().x() + 0.29, q.start().y() + 1.79, q.start().z() + 0.29);
        if (r.stands() == null) {
            out.add(new Fault.Found(Fault.EXCEPTION, -1, "stands is null"));
            return out;
        }
        Point at = q.start();
        Set<Pos> wanted = new HashSet<>(q.gravel()), mined = new HashSet<>();
        for (int i = 0; i < r.stands().size(); i++) {
            Stand s = r.stands().get(i);
            String who = "stand " + i + " " + s.feet();
            String bad = PathCheck.check(g, s.path(), drop);
            SimBlocks later = mined.isEmpty() ? g : without(g, mined);
            // Later stands may count on the gravel of the earlier ones being gone.
            if (bad != null && later != g && PathCheck.check(later, s.path(), drop) == null) bad = null;
            if (bad != null) out.add(new Fault.Found(Fault.PATH_INVALID, -1, who + ", " + bad));
            if (s.path().points().isEmpty()) return out;
            if (s.path().points().get(0).flatDistance(at) > (i == 0 ? 0.9 : 0.3)) out.add(new Fault.Found(Fault.PATH_BROKEN_UP, -1,
                    who + " starts at " + PathCheck.show(s.path().points().get(0)) + " but the player is at " + PathCheck.show(at)));
            Point end = s.path().end();
            at = end;
            if (Math.abs(s.feet().x() + 0.5 - end.x()) > 0.81 || Math.abs(s.feet().z() + 0.5 - end.z()) > 0.81 || Math.abs(s.feet().y() - end.y()) > 1.01)
                out.add(new Fault.Found(Fault.PATH_BROKEN_UP, -1, who + " but its path ends at " + PathCheck.show(end)));
            if (s.targets().isEmpty()) out.add(new Fault.Found(Fault.TARGET_UNKNOWN, -1, who + " has no targets"));
            Point eye = new Point(end.x(), end.y() + Oracle.EYE, end.z());
            for (Pos t : s.targets()) {
                if (!wanted.contains(t)) out.add(new Fault.Found(Fault.TARGET_UNKNOWN, -1, who + " wants " + t + " which was not asked for"));
                else if (mined.contains(t)) out.add(new Fault.Found(Fault.TARGET_UNKNOWN, -1, who + " wants " + t + " again"));
                else if (!Oracle.visible(g, eye, t, q.options().reach() + 0.02, 15) && (later == g || !Oracle.visible(later, eye, t, q.options().reach() + 0.02, 15)))
                    out.add(new Fault.Found(Fault.TARGET_UNSEEN, -1, who + " cannot see " + t + " from " + PathCheck.show(eye)));
            }
            mined.addAll(s.targets());
        }
        if (r.stands().size() > q.options().lookahead()) out.add(new Fault.Found(Fault.TARGET_UNKNOWN, -1, r.stands().size() + " stands, asked for " + q.options().lookahead()));
        if (r.toGoal() != null) {
            String bad = PathCheck.check(g, r.toGoal(), drop);
            if (bad != null) out.add(new Fault.Found(Fault.PATH_INVALID, -1, "to goal, " + bad));
            else if (r.toGoal().points().get(0).flatDistance(q.start()) > 0.9) out.add(new Fault.Found(Fault.PATH_BROKEN_UP, -1, "way to the goal starts away from the player"));
        }
        if (!full || !out.isEmpty()) return out;

        // Going around people is allowed, so places next to them do not have to be found.
        Set<Pos> avoid = new HashSet<>(q.avoid());
        for (Point p : q.obstacles()) for (int i = 0; i < 27; i++) avoid.add(p.block().offset(i % 3 - 1, i / 9 - 1, i / 3 % 3 - 1));
        Oracle o = new Oracle(g, q.options(), avoid);
        Oracle.Field must = null, may = o.may(q.start());
        if (startOk) must = o.must(q.start());
        if (r.stands().isEmpty()) {
            int c = must == null ? -1 : o.firstStand(must, q.gravel());
            if (c >= 0) out.add(new Fault.Found(Fault.MISSED_STAND, -1, "no stand, but from " + o.pos(c) + " one can mine " + o.plainTargets(c, q.gravel(), true)));
        } else {
            Stand s = r.stands().get(0);
            if (may.at(s.path().end()) < 0) out.add(new Fault.Found(Fault.IMPOSSIBLE_STAND, -1, "no way to " + s.feet()));
            length(o, must, s.path(), out);
        }
        if (q.goal() != null && r.stands().isEmpty()) goal(q, r, o, must, may, out);
        return out;
    }

    private static void goal(PlanRequest q, PlanResult r, Oracle o, Oracle.Field must, Oracle.Field may, List<Fault.Found> out) {
        Point goal = q.goal();
        boolean mustReach = must != null && must.at(goal) >= 0 && o.center(must.at(goal)).flatDistance(goal) < 0.1;
        if (r.toGoal() == null) {
            if (r.complete()) out.add(new Fault.Found(Fault.WRONG_COMPLETE, -1, "complete without a way"));
            if (must != null && must.order.size() > 1 && must.nearest(goal) < q.start().distance(goal) - 1.5)
                out.add(new Fault.Found(Fault.MISSED_GOAL, -1, "no way at all, but one can get to " + PathCheck.fmt(must.nearest(goal)) + " from the goal"));
            return;
        }
        Point end = r.toGoal().end();
        double left = end.distance(goal);
        if (r.complete() && left > 1.5) out.add(new Fault.Found(Fault.WRONG_COMPLETE, -1, "complete but ends " + PathCheck.fmt(left) + " from the goal"));
        if (mustReach && !r.complete()) out.add(new Fault.Found(Fault.MISSED_GOAL, -1, "goal can be reached but the way ends " + PathCheck.fmt(left) + " away"));
        else if (must != null && left > must.nearest(goal) + 1.5)
            out.add(new Fault.Found(Fault.MISSED_GOAL, -1, "ends " + PathCheck.fmt(left) + " from the goal, " + PathCheck.fmt(must.nearest(goal)) + " is possible"));
        if (may.at(end) < 0) out.add(new Fault.Found(Fault.IMPOSSIBLE_STAND, -1, "no way to " + PathCheck.show(end)));
        length(o, must, r.toGoal(), out);
    }

    private static void length(Oracle o, Oracle.Field must, NavPath p, List<Fault.Found> out) {
        int c = must == null ? -1 : must.at(p.end());
        if (c < 0) return;
        double mine = PathCheck.length(p.points()), best = PathCheck.length(must.path(c));
        if (mine > best * 1.6 + 4) out.add(new Fault.Found(Fault.PATH_TOO_LONG, -1, PathCheck.fmt(mine) + " blocks, " + PathCheck.fmt(best) + " is enough"));
    }

    private static SimBlocks without(SimBlocks g, Set<Pos> mined) {
        SimWorld w = new SimWorld(g.minX, g.minY, g.minZ, g.sizeX, g.sizeY, g.sizeZ, Kind.AIR);
        System.arraycopy(g.cells, 0, w.cells, 0, g.cells.length);
        for (Pos p : mined) w.put(p.x(), p.y(), p.z(), Kind.AIR);
        w.settle();
        return w;
    }
}
