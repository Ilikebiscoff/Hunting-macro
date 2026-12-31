package com.nablzz.addons.flint.path.sim;

import com.nablzz.addons.flint.path.Move;
import com.nablzz.addons.flint.path.NavPath;
import com.nablzz.addons.flint.path.PathPlanner;
import com.nablzz.addons.flint.path.PlanRequest;
import com.nablzz.addons.flint.path.PlanResult;
import com.nablzz.addons.flint.path.Point;
import com.nablzz.addons.flint.path.Pos;
import com.nablzz.addons.flint.path.Stand;

import java.util.ArrayList;
import java.util.List;

/** The oracle's own shortest way, cell by cell. Plain, but every step of it can be walked. */
class RefPlanner implements PathPlanner {
    @Override
    public PlanResult plan(PlanRequest q) {
        if (!(q.grid() instanceof SimBlocks g) || !Double.isFinite(q.start().x() + q.start().y() + q.start().z())) return new PlanResult(List.of(), null, false, "");
        Oracle o = new Oracle(g, q.options(), q.avoid());
        Oracle.Field f = o.must(q.start());
        int c = o.firstStand(f, q.gravel());
        if (c >= 0) {
            // A bit further on there may be a place with more than a glimpse of one block.
            int more = 0;
            for (int i : f.order) if (f.cost[i] >= f.cost[c] && more++ < 40 && o.plainTargets(i, q.gravel(), false).size() >= 3) {
                c = i;
                break;
            }
            List<Pos> targets = o.plainTargets(c, q.gravel(), false);
            return new PlanResult(List.of(new Stand(o.pos(c), targets, path(o, f, c, q.start()), 1)), null, false, "");
        }
        if (q.goal() == null || f.order.isEmpty()) return new PlanResult(List.of(), null, false, "");
        int best = -1;
        for (int i : f.order) if (best < 0 || o.center(i).distance(q.goal()) < o.center(best).distance(q.goal()) - 1e-9) best = i;
        return new PlanResult(List.of(), path(o, f, best, q.start()), o.center(best).distance(q.goal()) < 1, "");
    }

    NavPath path(Oracle o, Oracle.Field f, int cell, Point start) {
        List<Point> pts = new ArrayList<>(List.of(start));
        List<Move> moves = new ArrayList<>(List.of(Move.WALK));
        for (Point p : f.path(cell)) {
            double up = p.y() - pts.get(pts.size() - 1).y();
            boolean gap = pts.size() > 1 && p.flatDistance(pts.get(pts.size() - 1)) > 1.5;
            pts.add(p);
            moves.add(gap ? Move.GAP : up > 0.6 ? Move.STEP_UP : up < -0.6 ? Move.DROP : Move.WALK);
        }
        return new NavPath(pts, moves, f.cost[cell]);
    }
}
