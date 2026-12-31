package com.nablzz.addons.flint.path.sim;

import com.nablzz.addons.flint.path.Move;
import com.nablzz.addons.flint.path.NavPath;
import com.nablzz.addons.flint.path.Point;

import java.util.List;

/** Walks a path in small steps and says where a real player could not follow it. */
public final class PathCheck {
    /** Clipping a corner by up to 0.05 is fine, the player slides around it. */
    private static final double BODY = 0.25, SUPPORT = 0.3;
    private static final double STEP = 0.1;

    private PathCheck() {}

    /** Null when the path is fine, else what is wrong. */
    public static String check(SimBlocks g, NavPath path, int maxDrop) {
        return check(g, path, maxDrop, 1);
    }

    /** Like {@link #check(SimBlocks, NavPath, int)} but only from the segment that ends at point {@code from}. */
    public static String check(SimBlocks g, NavPath path, int maxDrop, int from) {
        List<Point> pts = path.points();
        if (pts.isEmpty()) return "path without points";
        if (path.moves().size() != pts.size()) return pts.size() + " points but " + path.moves().size() + " moves";
        if (!Double.isFinite(path.cost())) return "cost " + path.cost();
        for (Point p : pts) if (!Double.isFinite(p.x() + p.y() + p.z())) return "point " + p;
        for (int i = Math.max(1, from); i < pts.size(); i++) {
            String e = segment(g, pts.get(i - 1), pts.get(i), path.moves().get(i), maxDrop, i == 1);
            if (e != null) return "point " + i + " " + show(pts.get(i - 1)) + " -> " + show(pts.get(i)) + " " + path.moves().get(i) + ": " + e;
        }
        return null;
    }

    private static String segment(SimBlocks g, Point a, Point b, Move move, int maxDrop, boolean first) {
        double len = a.flatDistance(b);
        int n = Math.max(1, (int) Math.ceil(len / STEP));
        double h = a.y();
        if (move == Move.GAP) {
            if (len > 3.6) return "jumps " + fmt(len) + " blocks";
            double top = Math.max(a.y(), b.y());
            if (b.y() - a.y() > 1.25) return "jumps up " + fmt(b.y() - a.y());
            for (int i = 0; i <= n; i++) {
                double x = a.x() + (b.x() - a.x()) * i / n, z = a.z() + (b.z() - a.z()) * i / n;
                if (!body(g, x, top, z)) return "blocked in the jump at " + fmt(x) + " " + fmt(z);
                String bad = harm(g, x, top, z);
                if (bad != null) return bad;
            }
            return support(g, b.x(), b.y(), b.z(), 0.1) ? null : "nothing to land on";
        }
        double px = a.x(), pz = a.z();
        int loose = 0;
        // Gravel may have come down on the player; the way out of it has to be allowed.
        boolean buried = first && !body(g, a.x(), h, a.z());
        boolean air = first && !support(g, a.x(), h, a.z(), 0.02);
        for (int i = 0; i <= n; i++) {
            double x = a.x() + (b.x() - a.x()) * i / n, z = a.z() + (b.z() - a.z()) * i / n;
            boolean start = first && i == 0;
            if (!body(g, x, h, z)) {
                if (start || buried && i * STEP < 1) continue;
                double up = climb(g, x, h, z);
                if (Double.isNaN(up)) return "blocked at " + fmt(x) + " " + fmt(h) + " " + fmt(z);
                if (up - h > 0.6 + 1e-6) {
                    if (move != Move.STEP_UP) return "climbs " + fmt(up - h) + " at " + fmt(x) + " " + fmt(z) + " without STEP_UP";
                    if (!body(g, px, up, pz)) return "no room to jump at " + fmt(px) + " " + fmt(pz);
                }
                h = up;
                loose = 0;
            } else if (support(g, x, h, z, 0.02)) loose = 0;
            else if (++loose > 2 || i == n) {
                // A player gets across up to 0.2 without ground, over the corner of a hole: the step-up catches the far side.
                double down = below(g, x, h, z);
                double drop = h - down;
                if (start || first && i * STEP < 0.8) {
                    // The start may be in the air or lean over an edge; follow it down once it is off the edge.
                    if (!Double.isNaN(down) && (air || drop <= maxDrop + 0.01)) h = down;
                    continue;
                }
                if (Double.isNaN(down) || drop > maxDrop + 0.01) return "over a drop of " + (Double.isNaN(down) ? "no floor" : fmt(drop)) + " at " + fmt(x) + " " + fmt(z);
                if (drop > 1.01 && move != Move.DROP) return "drops " + fmt(drop) + " at " + fmt(x) + " " + fmt(z) + " without DROP";
                h = down;
            }
            if (!start) {
                String bad = harm(g, x, h, z);
                if (bad != null) return bad;
            }
            px = x;
            pz = z;
        }
        // The last point of a drop may still lean on the edge above.
        if (Math.abs(h - b.y()) > 0.1) {
            int bx = SimBlocks.floor(b.x()), bz = SimBlocks.floor(b.z());
            boolean leaning = h > b.y() && (air || h - b.y() <= maxDrop + 0.01) && support1(g, bx, bz, b.y());
            if (!leaning) return "ends at height " + fmt(h) + " instead of " + fmt(b.y());
        }
        return null;
    }

    private static boolean support1(SimBlocks g, int x, int z, double y) {
        for (int c = SimBlocks.floor(y - 0.01) - 1; c <= SimBlocks.floor(y); c++) if (g.kind(x, c, z).top > 0 && Math.abs(c + g.kind(x, c, z).top - y) < 0.02) return true;
        return false;
    }

    static boolean body(SimBlocks g, double x, double y, double z) {
        return g.free(x - BODY, y + 0.01, z - BODY, x + BODY, y + 1.79, z + BODY);
    }

    static boolean support(SimBlocks g, double x, double y, double z, double tolerance) {
        double r = SUPPORT - 0.001;
        return !g.free(x - r, y - tolerance - 0.001, z - r, x + r, y + 0.001, z + r);
    }

    /** Lowest feet height above h, at most 1.25 up, where the player fits. */
    private static double climb(SimBlocks g, double x, double h, double z) {
        for (double up = 0.0625; up <= 1.25; up += 0.0625) {
            double y = Math.floor((h + up) * 16 + 1e-6) / 16;
            if (body(g, x, y, z) && support(g, x, y, z, 0.02)) return y;
        }
        return Double.NaN;
    }

    private static double below(SimBlocks g, double x, double h, double z) {
        for (double y = Math.floor(h * 16 - 1e-6) / 16; y > h - 40; y -= 0.0625) {
            if (y < g.minY) return Double.NaN;
            if (support(g, x, y, z, 0.02)) return y;
        }
        return Double.NaN;
    }

    private static String harm(SimBlocks g, double x, double y, double z) {
        for (int by = SimBlocks.floor(y + 0.01); by <= SimBlocks.floor(y + 1.79); by++)
            for (int bz = SimBlocks.floor(z - BODY); bz <= SimBlocks.floor(z + BODY); bz++)
                for (int bx = SimBlocks.floor(x - BODY); bx <= SimBlocks.floor(x + BODY); bx++) {
                    Kind k = g.kind(bx, by, bz);
                    if (k.hazard() || k.fluid()) return "touches " + k + " at " + bx + " " + by + " " + bz;
                }
        Kind under = g.kind(SimBlocks.floor(x), SimBlocks.floor(y - 0.01), SimBlocks.floor(z));
        return under.hazard() ? "stands on " + under + " at " + fmt(x) + " " + fmt(z) : null;
    }

    static double length(List<Point> pts) {
        double l = 0;
        for (int i = 1; i < pts.size(); i++) l += pts.get(i).distance(pts.get(i - 1));
        return l;
    }

    static String fmt(double v) {
        return String.valueOf(Math.round(v * 100) / 100.0);
    }

    static String show(Point p) {
        return "(" + fmt(p.x()) + " " + fmt(p.y()) + " " + fmt(p.z()) + ")";
    }
}
