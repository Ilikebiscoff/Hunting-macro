package com.nablzz.addons.flint.path;

import java.util.List;

/** A {@link NavPath} measured by distance walked, with the questions the walker asks about it. */
final class Route {
    final NavPath path;
    /** Distance along the path at each point. */
    final double[] at;
    final double length;
    private final Point[] points;
    private final Move[] moves;

    /** Results of the last {@link #project}. */
    double along, off;

    Route(NavPath path) {
        this.path = path;
        points = path.points().toArray(Point[]::new);
        List<Move> m = path.moves();
        moves = m.toArray(Move[]::new);
        at = new double[points.length];
        for (int i = 1; i < points.length; i++) at[i] = at[i - 1] + points[i].flatDistance(points[i - 1]);
        length = at[points.length - 1];
    }

    int size() {
        return points.length;
    }

    Point point(int i) {
        return points[i];
    }

    Move move(int i) {
        return moves[i];
    }

    /**
     * Nearest place on the path from one block before {@code passed} to {@code to}. A body below a step that comes
     * after {@code passed} has not climbed it, however close it is, so the path from the face of that step on is left out.
     * A body on the ground is not on a part of the path deep below it either.
     */
    void project(double x, double y, double z, boolean ground, double passed, double to) {
        double from = passed - 1;
        from = Math.clamp(from, 0, length);
        to = Math.clamp(to, from, length);
        off = Double.POSITIVE_INFINITY;
        along = from;
        for (int i = Math.max(1, segment(from)); i < points.length && (at[i - 1] <= to || i == 1); i++) {
            Point a = points[i - 1], b = points[i];
            boolean below = y < b.y() - Terrain.STEP - 0.01 && at[i] - 0.7 > passed;
            double hi = below ? Math.max(at[i - 1], Math.min(to, at[i] - 0.75)) : Math.min(to, at[i]);
            double len = at[i] - at[i - 1], t = 0;
            if (len > 1e-6) {
                t = ((x - a.x()) * (b.x() - a.x()) + (z - a.z()) * (b.z() - a.z())) / (len * len);
                double top = Math.max(0, hi - at[i - 1]) / len;
                t = Math.clamp(t, Math.min(top, Math.max(0, from - at[i - 1]) / len), top);
            }
            double d = Math.hypot(a.x() + (b.x() - a.x()) * t - x, a.z() + (b.z() - a.z()) * t - z);
            if (ground) d += Math.max(0, y - Math.max(a.y(), b.y()) - 0.6);
            if (d < off - 1e-9 || d < off + 0.02 && t > 0) {
                off = d;
                along = at[i - 1] + len * t;
            }
            if (below) break;
        }
        if (points.length == 1) off = Math.hypot(points[0].x() - x, points[0].z() - z);
    }

    /** Number of the point that ends the stretch containing this distance. */
    int segment(double s) {
        int i = 1;
        while (i < points.length - 1 && at[i] < s) i++;
        return Math.min(i, points.length - 1);
    }

    Point pointAt(double s) {
        if (points.length == 1) return points[0];
        int i = segment(s);
        Point a = points[i - 1], b = points[i];
        double len = at[i] - at[i - 1], t = len < 1e-6 ? 1 : Math.clamp((s - at[i - 1]) / len, 0, 1);
        double y = moves[i] == Move.WALK ? a.y() + (b.y() - a.y()) * t : at[i] - s < 0.5 ? b.y() : a.y();
        return new Point(a.x() + (b.x() - a.x()) * t, y, a.z() + (b.z() - a.z()) * t);
    }

    /** Lowest standing height between two distances. */
    double lowest(double from, double to) {
        double y = Math.min(pointAt(from).y(), pointAt(to).y());
        for (int i = 0; i < points.length; i++) if (at[i] >= from && at[i] <= to) y = Math.min(y, points[i].y());
        return y;
    }

    /** The deepest single drop between two distances. */
    double deepestDrop(double from, double to) {
        double d = 0;
        for (int i = 1; i < points.length; i++) if (at[i] >= from && at[i] <= to) d = Math.max(d, points[i - 1].y() - points[i].y());
        return d;
    }

    double highest(double from, double to) {
        double y = Math.max(pointAt(from).y(), pointAt(to).y());
        for (int i = 0; i < points.length; i++) if (at[i] >= from && at[i] <= to) y = Math.max(y, points[i].y());
        return y;
    }

    /** Whether a body at this height can carry on from here: hardly below the path, or above it and able to drop down. */
    boolean level(double s, double y) {
        return y > lowest(s - 2, s + 2) - 1.3 && y < highest(s - 2, s + 2) + 3;
    }

    /** The next point that has to be jumped to, or -1. */
    int nextJump(double s, double y) {
        for (int i = 1; i < points.length; i++) {
            if (at[i] < s - 0.3) continue;
            if (moves[i] == Move.GAP && at[i] - 0.8 > s) return i;
            if (moves[i] == Move.STEP_UP && points[i].y() > y + Terrain.STEP) return i;
        }
        return -1;
    }

    /** Whether the path from one distance on stays within half a block or so of the straight line to another. */
    boolean nearlyStraight(double from, double to) {
        Point a = pointAt(from), b = pointAt(to);
        double dx = b.x() - a.x(), dz = b.z() - a.z(), len = Math.hypot(dx, dz);
        for (int i = 0; i < points.length; i++) {
            if (at[i] <= from || at[i] >= to) continue;
            double px = points[i].x() - a.x(), pz = points[i].z() - a.z();
            if ((len < 1e-6 ? Math.hypot(px, pz) : Math.abs(px * dz - pz * dx) / len) > 0.7) return false;
        }
        return true;
    }

    /** Distance at which the path can no longer be walked in this terrain, or infinity. */
    double brokenAt(Terrain t, double from, double to) {
        for (int i = Math.max(1, segment(from)); i < points.length && at[i - 1] < to; i++) {
            Point a = points[i - 1], b = points[i];
            if (moves[i] != Move.WALK) {
                if (!passable(t, a, b, moves[i])) return Math.max(from, at[i] - 0.5);
                continue;
            }
            double len = at[i] - at[i - 1];
            int parts = Math.max(1, (int) Math.ceil(len));
            for (int k = 0; k < parts; k++) {
                double s0 = at[i - 1] + len * k / parts, s1 = at[i - 1] + len * (k + 1) / parts;
                if (s1 <= from) continue;
                if (!walkable(t, pointAt(s0), pointAt(s1), s0 < 0.8)) return Math.max(from, s0);
            }
        }
        return Double.POSITIVE_INFINITY;
    }

    private static boolean passable(Terrain t, Point a, Point b, Move move) {
        int ax = Terrain.floor(a.x()), az = Terrain.floor(a.z()), bx = Terrain.floor(b.x()), bz = Terrain.floor(b.z());
        double high = Math.max(a.y(), b.y());
        if (Double.isNaN(t.standBetween(bx, bz, b.y() - 0.1, b.y() + 0.1))) return false;
        if (!t.free(bx, bz, b.y(), high + Terrain.TALL)) return false;
        if (move == Move.STEP_UP) return t.free(ax, az, a.y() + Terrain.STEP, high + Terrain.TALL);
        return move != Move.GAP || t.free((ax + bx) >> 1, (az + bz) >> 1, high, high + Terrain.TALL);
    }

    /**
     * @param start near the start the body may still hang over the edge of its first cell, and what it is in already
     *              cannot be in its way: a fence is thinner than its cell
     */
    private boolean walkable(Terrain t, Point a, Point b, boolean start) {
        double low = Math.min(a.y(), b.y()), high = Math.max(a.y(), b.y());
        return (start || Terrain.sweep(a.x(), a.z(), b.x(), b.z(), 0,
                (x, z) -> !Double.isNaN(t.standBetween(x, z, low - 0.65, high + 0.65))))
                && Terrain.sweep(a.x(), a.z(), b.x(), b.z(), 0.28,
                (x, z) -> start && startsIn(x, z) || t.free(x, z, high + 0.65, high + Terrain.TALL) && !t.burns(x, Terrain.floor(low - 0.01), z)
                        && !t.grid.hazard(x, Terrain.floor(low + 0.01), z));
    }

    private boolean startsIn(int x, int z) {
        Point p = points[0];
        return x > p.x() - 1.3 && x < p.x() + 0.3 && z > p.z() - 1.3 && z < p.z() + 0.3;
    }
}
