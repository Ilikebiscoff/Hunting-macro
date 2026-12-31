package com.nablzz.addons.movement;

import java.util.ArrayList;
import java.util.List;

/** The way still to be walked, cut into short steps, and how much of it a teleport would save. */
final class PathLine {
    /** A place in the world (feet or eyes). */
    record P(double x, double y, double z) {
        double dist(P o) {
            return Math.sqrt((x - o.x) * (x - o.x) + (y - o.y) * (y - o.y) + (z - o.z) * (z - o.z));
        }

        double flat(P o) {
            return Math.hypot(x - o.x, z - o.z);
        }
    }

    /** Longer paths are cut off here: nothing teleports further. */
    private static final double MAX = 160;
    /** A landing place this close to the path counts as being on it. */
    private static final double SIDE = 1.5, UP = 1.6;

    private final List<P> pts = new ArrayList<>();
    private final double[] left;
    /** False when the path was cut off, so its last point is not the goal. */
    final boolean complete;

    PathLine(P start, List<P> ahead) {
        pts.add(start);
        double len = 0;
        boolean all = true;
        P prev = start;
        for (P p : ahead) {
            double d = prev.dist(p);
            if (d < 1e-6) continue;
            int n = (int) Math.ceil(Math.min(d, MAX - len));
            for (int k = 1; k <= n; k++) {
                double f = Math.min(1, k / Math.ceil(d));
                pts.add(new P(prev.x + (p.x - prev.x) * f, prev.y + (p.y - prev.y) * f, prev.z + (p.z - prev.z) * f));
            }
            len += d;
            prev = p;
            if (len >= MAX) {
                all = false;
                break;
            }
        }
        complete = all;
        left = new double[pts.size()];
        for (int i = pts.size() - 2; i >= 0; i--) left[i] = left[i + 1] + pts.get(i).dist(pts.get(i + 1));
    }

    int size() {
        return pts.size();
    }

    P at(int i) {
        return pts.get(i);
    }

    P goal() {
        return pts.get(pts.size() - 1);
    }

    /** Blocks still to walk. */
    double total() {
        return left[0];
    }

    /** Blocks saved by standing at {@code land}, which belongs to point {@code i}. */
    double gainAt(int i, P land) {
        return left[0] - left[i] - land.dist(pts.get(i));
    }

    /** Blocks saved by standing at {@code land}; -1 when that is not on the path. */
    double gain(P land) {
        int best = -1;
        double bd = Double.MAX_VALUE;
        for (int i = 0; i < pts.size(); i++) {
            P q = pts.get(i);
            if (q.flat(land) > SIDE || Math.abs(q.y - land.y) > UP) continue;
            double d = q.dist(land);
            if (d < bd) {
                bd = d;
                best = i;
            }
        }
        return best < 0 ? -1 : gainAt(best, land);
    }

    /** Whether somebody who came from {@code from} and stands at {@code land} has gone past the goal. */
    boolean pastGoal(P from, P land) {
        P g = goal();
        if (!complete || g.flat(land) <= 0.75) return false; // the goal's own block is fine
        return (g.x - land.x) * (land.x - from.x) + (g.z - land.z) * (land.z - from.z) < -1e-6;
    }
}
