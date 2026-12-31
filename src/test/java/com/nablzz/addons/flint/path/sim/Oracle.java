package com.nablzz.addons.flint.path.sim;

import com.nablzz.addons.flint.path.PlanRequest;
import com.nablzz.addons.flint.path.Point;
import com.nablzz.addons.flint.path.Pos;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Exhaustive search over every place a player can stand in the middle of a cell, from the vanilla rules only.
 *
 * <p>Two answers, because some moves are a matter of taste. MUST is what any planner has to find: walking, steps of up to
 * one block and drops, side by side, away from anything that hurts. MAY is the most that is physically possible under
 * the options: also over corners, up 1.25, next to lava, through cobwebs. A planner fails when it misses a MUST place or
 * uses one outside MAY.
 */
public final class Oracle {
    public static final double EYE = 1.62F;
    private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
    private static final double R = 0.3;

    final SimBlocks g;
    private final PlanRequest.Options options;
    private final Set<Pos> avoid;
    /** Feet height of the standing place in each cell, NaN when there is none. */
    private final double[] feet;
    private final boolean[] risky;

    public Oracle(SimBlocks g, PlanRequest.Options options, Set<Pos> avoid) {
        this.g = g;
        this.options = options;
        this.avoid = avoid;
        feet = new double[g.sizeX * g.sizeY * g.sizeZ];
        risky = new boolean[feet.length];
        for (int y = g.minY, i = 0; y < g.minY + g.sizeY; y++)
            for (int z = g.minZ; z < g.minZ + g.sizeZ; z++)
                for (int x = g.minX; x < g.minX + g.sizeX; x++, i++) {
                    feet[i] = place(x, y, z);
                    risky[i] = !Double.isNaN(feet[i]) && risky(x, y, z);
                }
    }

    private double place(int x, int y, int z) {
        Kind here = g.kind(x, y, z), below = g.kind(x, y - 1, z);
        double h;
        if (here.top > 0 && here.top < 1 && !here.hazard()) h = y + here.top;
        else if (here.top == 0 && !here.fluid() && below.top == 1 && below != Kind.UNKNOWN && !below.hazard()) h = y;
        else return Double.NaN;
        return clear(x, z, h, h + 1.8) ? h : Double.NaN;
    }

    /** The column is empty between two heights: no blocks, fluids or things that hurt. */
    private boolean clear(int x, int z, double from, double to) {
        for (int y = SimBlocks.floor(from + 1e-6) - 1; y <= SimBlocks.floor(to - 1e-6); y++) {
            Kind k = g.kind(x, y, z);
            if (k.top > 0 && y + k.top > from + 1e-6) return false;
            if (y >= SimBlocks.floor(from + 1e-6) && (k.fluid() || k.hazard())) return false;
        }
        return true;
    }

    private boolean risky(int x, int y, int z) {
        if (avoid.contains(new Pos(x, y, z)) || avoid.contains(new Pos(x, y - 1, z))) return true;
        if (g.slow(x, y - 1, z) || web(x, z, y, y + 1)) return true;
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++)
                for (int b = y - 1; b <= y + 1; b++) {
                    Kind k = g.kind(x + dx, b, z + dz);
                    if (k.hazard() || k.fluid()) return true;
                }
        return false;
    }

    /** A cobweb in or right next to the column, where the player's side can catch in it. */
    private boolean web(int x, int z, int from, int to) {
        for (int y = from; y <= to; y++) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (g.kind(x + dx, y, z + dz) == Kind.COBWEB) return true;
        return false;
    }

    /** Where the search got to: feet height, cost and the way back for each cell. */
    public final class Field {
        final double[] cost = new double[feet.length];
        final int[] from = new int[feet.length];
        /** Cells in the order they were reached, nearest first. */
        final List<Integer> order = new ArrayList<>();

        public boolean has(int cell) {
            return cost[cell] < 1e9;
        }

        /** The reached cell a player standing at p uses, or -1. Off-centre positions may lean on a neighbour. */
        public int at(Point p) {
            int best = -1;
            double bd = 9;
            for (int x = SimBlocks.floor(p.x() - R - 0.01); x <= SimBlocks.floor(p.x() + R + 0.01); x++)
                for (int z = SimBlocks.floor(p.z() - R - 0.01); z <= SimBlocks.floor(p.z() + R + 0.01); z++)
                    for (int y = SimBlocks.floor(p.y() - 0.2); y <= SimBlocks.floor(p.y() + 0.2); y++) {
                        int i = g.index(x, y, z);
                        if (i < 0 || !has(i) || Math.abs(feet[i] - p.y()) > 0.2) continue;
                        double d = Math.hypot(x + 0.5 - p.x(), z + 0.5 - p.z());
                        if (d < bd) {
                            bd = d;
                            best = i;
                        }
                    }
            return best;
        }

        public List<Point> path(int cell) {
            List<Point> l = new ArrayList<>();
            for (int c = cell; c >= 0; c = from[c]) l.add(center(c));
            java.util.Collections.reverse(l);
            return l;
        }

        public double nearest(Point goal) {
            double d = 1e9;
            for (int c : order) d = Math.min(d, center(c).distance(goal));
            return d;
        }
    }

    public Point center(int cell) {
        return new Point(g.minX + cell % g.sizeX + 0.5, feet[cell], g.minZ + cell / g.sizeX % g.sizeZ + 0.5);
    }

    public Pos pos(int cell) {
        return new Pos(g.minX + cell % g.sizeX, g.minY + cell / (g.sizeX * g.sizeZ), g.minZ + cell / g.sizeX % g.sizeZ);
    }

    public boolean standable(int x, int y, int z) {
        int i = g.index(x, y, z);
        return i >= 0 && !Double.isNaN(feet[i]);
    }

    /** Every place that has to be found from here. */
    public Field must(Point start) {
        return search(seeds(start, false), false);
    }

    /** Every place that can possibly be reached from here. */
    public Field may(Point start) {
        return search(seeds(start, true), true);
    }

    private Set<Integer> seeds(Point s, boolean may) {
        Set<Integer> out = new HashSet<>();
        int cx = SimBlocks.floor(s.x()), cz = SimBlocks.floor(s.z());
        int mid = floorBelow(cx, cz, s.y());
        boolean midNear = mid >= 0 && s.y() - feet[mid] < 1.01;
        if (mid >= 0) out.add(mid);
        double r = may ? 1.3 : R;
        if (may || !midNear) {
            boolean edge = false;
            Set<Integer> leaning = new HashSet<>();
            for (int x = SimBlocks.floor(s.x() - r); x <= SimBlocks.floor(s.x() + r); x++)
                for (int z = SimBlocks.floor(s.z() - r); z <= SimBlocks.floor(s.z() + r); z++) {
                    int c = floorBelow(x, z, s.y());
                    if (c < 0 || !may && s.y() - feet[c] > 0.1) continue;
                    leaning.add(c);
                    edge = true;
                }
            if (!may && edge) out.clear();
            out.addAll(leaning);
        }
        return out;
    }

    private int floorBelow(int x, int z, double y) {
        for (int b = SimBlocks.floor(y + 0.1); b >= g.minY; b--) {
            int i = g.index(x, b, z);
            if (i < 0) return -1;
            if (!Double.isNaN(feet[i]) && feet[i] <= y + 0.1) return i;
            if (g.kind(x, b, z).full()) return -1;
        }
        return -1;
    }

    private Field search(Collection<Integer> seeds, boolean may) {
        Field f = new Field();
        Arrays.fill(f.cost, 1e9);
        Arrays.fill(f.from, -1);
        PriorityQueue<double[]> open = new PriorityQueue<>((a, b) -> a[0] != b[0] ? Double.compare(a[0], b[0]) : Double.compare(a[1], b[1]));
        for (int s : seeds) {
            f.cost[s] = 0;
            open.add(new double[]{0, s});
        }
        boolean[] done = new boolean[feet.length];
        while (!open.isEmpty()) {
            int a = (int) open.poll()[1];
            if (done[a]) continue;
            done[a] = true;
            f.order.add(a);
            int ax = a % g.sizeX + g.minX, az = a / g.sizeX % g.sizeZ + g.minZ, ay = a / (g.sizeX * g.sizeZ) + g.minY;
            for (int d = 0; d < DIRS.length; d++) {
                int dx = DIRS[d][0], dz = DIRS[d][1];
                for (int by = ay + 2; by >= ay - options.maxDrop() - 1; by--) {
                    int b = g.index(ax + dx, by, az + dz);
                    if (b < 0 || Double.isNaN(feet[b]) || !edge(a, b, ax, az, dx, dz, may)) continue;
                    relax(f, open, a, b, (d < 4 ? 1 : 1.4142) + Math.abs(feet[b] - feet[a]) * 0.5);
                }
                if (options.gapJumps() && d < 4)
                    for (int by = ay + 2; by >= ay - options.maxDrop() - 1; by--) {
                        int b = g.index(ax + 2 * dx, by, az + 2 * dz);
                        if (b < 0 || Double.isNaN(feet[b]) || feet[b] - feet[a] > (may ? 1.25 : 0) || feet[a] - feet[b] > options.maxDrop() + 1e-6) continue;
                        if (!may && risky[b]) continue;
                        double h = Math.max(feet[a], feet[b]), room = h + (may ? 1.8 : 3.1);
                        if (clear(ax, az, feet[a], room) && clear(ax + dx, az + dz, h, room) && clear(ax + 2 * dx, az + 2 * dz, feet[b], room))
                            relax(f, open, a, b, 2.5);
                    }
            }
        }
        return f;
    }

    private static void relax(Field f, PriorityQueue<double[]> open, int a, int b, double c) {
        if (f.cost[a] + c < f.cost[b] - 1e-9) {
            f.cost[b] = f.cost[a] + c;
            f.from[b] = a;
            open.add(new double[]{f.cost[b], b});
        }
    }

    private boolean edge(int a, int b, int ax, int az, int dx, int dz, boolean may) {
        double up = feet[b] - feet[a], h = Math.max(feet[a], feet[b]);
        if (up > (may ? 1.25 : 1.0) + 1e-6 || -up > options.maxDrop() + 1e-6) return false;
        if (!may && risky[b]) return false;
        // Falling through a cobweb takes 13 seconds a block.
        if (!may && web(ax + dx, az + dz, SimBlocks.floor(feet[b]), SimBlocks.floor(h + 1.8))) return false;
        if (!clear(ax, az, feet[a], h + 1.8) || !clear(ax + dx, az + dz, feet[b], h + 1.8)) return false;
        if (dx == 0 || dz == 0) return true;
        boolean one = clear(ax + dx, az, h, h + 1.8), two = clear(ax, az + dz, h, h + 1.8);
        // MUST counts corners only where a plain walk around them exists anyway, so they just shorten the way.
        return may ? one || two : one && two && Math.abs(up) < 0.6 && level(ax + dx, az, h) && level(ax, az + dz, h);
    }

    private boolean level(int x, int z, double h) {
        for (int y = SimBlocks.floor(h) - 1; y <= SimBlocks.floor(h) + 1; y++) {
            int i = g.index(x, y, z);
            if (i >= 0 && Math.abs(feet[i] - h) < 0.6 && !risky[i]) return true;
        }
        return false;
    }

    /** The first reached cell from which some gravel is plainly visible, or -1. */
    public int firstStand(Field must, Collection<Pos> gravel) {
        for (int c : must.order) if (!plainTargets(c, gravel, true).isEmpty()) return c;
        return -1;
    }

    /** Gravel with the middle of a face in clear view from the middle of the cell, well within reach. Not the floor itself. */
    public List<Pos> plainTargets(int cell, Collection<Pos> gravel, boolean one) {
        Point p = center(cell), eye = new Point(p.x(), p.y() + EYE, p.z());
        List<Pos> out = new ArrayList<>();
        for (Pos t : gravel) {
            if (Math.abs(t.x() + 0.5 - eye.x()) > options.reach() + 1 || Math.abs(t.z() + 0.5 - eye.z()) > options.reach() + 1) continue;
            if (t.x() == SimBlocks.floor(p.x()) && t.z() == SimBlocks.floor(p.z()) && t.y() < p.y()) continue;
            if (!visible(g, eye, t, options.reach() - 0.25, 1)) continue;
            out.add(t);
            if (one) break;
        }
        return out;
    }

    /** Some of n x n points on the faces of the block is within reach and not hidden. */
    public static boolean visible(SimBlocks g, Point eye, Pos t, double reach, int n) {
        double[] e = {eye.x() - t.x(), eye.y() - t.y(), eye.z() - t.z()};
        double near = 0;
        for (double v : e) near += v < 0 ? v * v : v > 1 ? (v - 1) * (v - 1) : 0;
        if (near > reach * reach) return false;
        for (int a = 0; a < 3; a++) {
            if (e[a] >= 0 && e[a] <= 1) continue;
            double side = e[a] < 0 ? 0 : 1;
            for (int i = 0; i < n; i++)
                for (int j = 0; j < n; j++) {
                    double[] p = new double[3];
                    p[a] = side;
                    p[(a + 1) % 3] = n == 1 ? 0.5 : 0.01 + 0.98 * i / (n - 1);
                    p[(a + 2) % 3] = n == 1 ? 0.5 : 0.01 + 0.98 * j / (n - 1);
                    Point q = new Point(t.x() + p[0], t.y() + p[1], t.z() + p[2]);
                    if (q.distance(eye) > reach) continue;
                    p[a] = side == 0 ? 0.001 : 0.999;
                    if (t.equals(g.ray(eye, new Point(t.x() + p[0], t.y() + p[1], t.z() + p[2])))) return true;
                }
        }
        return false;
    }
}
