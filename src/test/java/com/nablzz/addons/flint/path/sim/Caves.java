package com.nablzz.addons.flint.path.sim;

import com.nablzz.addons.flint.path.PlanRequest;
import com.nablzz.addons.flint.path.Point;
import com.nablzz.addons.flint.path.Pos;

import java.util.Random;
import java.util.Set;

/** Random gravel caves. The same seed always gives the same cave, start and goal. */
public final class Caves {
    static final int X = 40, Y = 20, Z = 40;

    private Caves() {}

    public static SimWorld make(long seed) {
        for (int attempt = 0; attempt < 20; attempt++) {
            Random r = new Random(seed * 1000 + attempt);
            SimWorld w = new SimWorld(0, 0, 0, X, Y, Z, Kind.STONE);
            if (r.nextInt(3) == 0) cellular(w, r);
            else tunnels(w, r);
            decorate(w, r);
            w.settle();
            if (place(w, r)) return w;
        }
        throw new IllegalStateException("no usable cave for seed " + seed);
    }

    /** A loop of tunnels at changing heights, with one or two shortcuts and dead ends. */
    private static void tunnels(SimWorld w, Random r) {
        int n = 5 + r.nextInt(4);
        double[][] p = new double[n][];
        double y = 5 + r.nextInt(4);
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n, d = 0.6 + r.nextDouble() * 0.4;
            y = Math.max(3, Math.min(12, y + r.nextInt(5) - 2));
            p[i] = new double[]{X / 2.0 + Math.cos(a) * d * (X / 2.0 - 5), y, Z / 2.0 + Math.sin(a) * d * (Z / 2.0 - 5)};
        }
        double wide = 0.8 + r.nextDouble() * 2;
        for (int i = 0; i < n; i++) carve(w, r, p[i], p[(i + 1) % n], wide * (0.7 + r.nextDouble() * 0.6), 2 + r.nextInt(4));
        for (int i = r.nextInt(3); i > 0; i--) carve(w, r, p[r.nextInt(n)], p[r.nextInt(n)], 0.6 + r.nextDouble(), 2 + r.nextInt(2));
        for (int i = r.nextInt(4); i > 0; i--) {
            double[] a = p[r.nextInt(n)];
            carve(w, r, a, new double[]{4 + r.nextInt(X - 8), a[1], 4 + r.nextInt(Z - 8)}, 0.6 + r.nextDouble(), 2 + r.nextInt(2));
        }
    }

    private static void carve(SimWorld w, Random r, double[] a, double[] b, double radius, int height) {
        double len = Math.hypot(b[0] - a[0], b[2] - a[2]);
        int n = (int) Math.ceil(len * 2) + 1;
        double bend = (r.nextDouble() - 0.5) * len * 0.3;
        for (int i = 0; i <= n; i++) {
            double t = (double) i / n, side = Math.sin(t * Math.PI) * bend;
            double cx = a[0] + (b[0] - a[0]) * t - (b[2] - a[2]) / (len + 1e-9) * side, cz = a[2] + (b[2] - a[2]) * t + (b[0] - a[0]) / (len + 1e-9) * side;
            int floor = (int) Math.round(a[1] + (b[1] - a[1]) * t);
            double rr = radius + (r.nextDouble() - 0.5) * 0.6;
            for (int z = (int) (cz - rr); z <= cz + rr; z++)
                for (int x = (int) (cx - rr); x <= cx + rr; x++) {
                    if (x < 2 || z < 2 || x >= X - 2 || z >= Z - 2 || Math.hypot(x + 0.5 - cx, z + 0.5 - cz) > Math.max(0.75, rr)) continue;
                    for (int y = floor; y < Math.min(Y - 2, floor + height); y++) w.put(x, y, z, Kind.AIR);
                }
        }
    }

    /** Open halls from a cellular automaton, with an uneven floor and roof. */
    private static void cellular(SimWorld w, Random r) {
        boolean[][] open = new boolean[X][Z];
        double fill = 0.5 + r.nextDouble() * 0.12;
        for (int x = 2; x < X - 2; x++) for (int z = 2; z < Z - 2; z++) open[x][z] = r.nextDouble() < fill;
        for (int i = 0; i < 4; i++) {
            boolean[][] next = new boolean[X][Z];
            for (int x = 2; x < X - 2; x++)
                for (int z = 2; z < Z - 2; z++) {
                    int n = 0;
                    for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) if (open[x + a][z + b]) n++;
                    next[x][z] = n >= 5;
                }
            open = next;
        }
        double[] f = {r.nextDouble() * 6, r.nextDouble() * 6, 0.1 + r.nextDouble() * 0.25, 1 + r.nextDouble() * 3};
        int tall = 2 + r.nextInt(3);
        for (int x = 2; x < X - 2; x++)
            for (int z = 2; z < Z - 2; z++) {
                if (!open[x][z]) continue;
                int floor = (int) Math.round(6 + f[3] * Math.sin(f[0] + x * f[2]) * Math.cos(f[1] + z * f[2]));
                for (int y = floor; y < Math.min(Y - 2, floor + tall + r.nextInt(2)); y++) w.put(x, y, z, Kind.AIR);
            }
    }

    private static void decorate(SimWorld w, Random r) {
        double gravel = 0.15 + r.nextDouble() * 0.6;
        int thick = 1 + r.nextInt(3);
        // Walls: patches of gravel, some blocks deep.
        double[] n = {r.nextDouble() * 9, r.nextDouble() * 9, r.nextDouble() * 9};
        SimBlocks bare = w.snapshot();
        for (int y = 2; y < Y - 2; y++)
            for (int z = 2; z < Z - 2; z++)
                for (int x = 2; x < X - 2; x++) {
                    if (bare.kind(x, y, z) != Kind.STONE || bare.kind(x, y + 1, z) == Kind.AIR && r.nextInt(4) > 0) continue;
                    boolean wall = false;
                    for (int d = 1; d <= thick; d++) wall |= bare.kind(x + d, y, z) == Kind.AIR || bare.kind(x - d, y, z) == Kind.AIR || bare.kind(x, y, z + d) == Kind.AIR || bare.kind(x, y, z - d) == Kind.AIR;
                    double noise = 0.5 + 0.5 * Math.sin(x * 0.7 + n[0]) * Math.sin(z * 0.6 + n[1]) * Math.cos(y * 0.5 + n[2]);
                    if (wall && noise * 0.6 + r.nextDouble() * 0.4 < gravel) w.put(x, y, z, Kind.GRAVEL);
                }
        int slabs = r.nextInt(20), piles = r.nextInt(25), pillars = r.nextInt(12), pits = r.nextInt(5), pools = r.nextInt(3), webs = r.nextInt(3), fences = r.nextInt(4), cacti = r.nextInt(3);
        Kind pool = r.nextBoolean() ? Kind.WATER : Kind.LAVA;
        for (int i = 0; i < slabs + piles + pillars + pits + pools + webs + fences + cacti; i++) {
            int x = 3 + r.nextInt(X - 6), z = 3 + r.nextInt(Z - 6), y = Y - 3;
            while (y > 1 && !(w.kind(x, y, z) == Kind.AIR && w.kind(x, y - 1, z).full())) y--;
            if (y <= 2) continue;
            int k = i;
            if ((k -= slabs) < 0) w.put(x, y, z, Kind.SLAB);
            else if ((k -= piles) < 0) {
                w.put(x, y, z, Kind.GRAVEL);
                if (r.nextInt(3) == 0 && w.kind(x, y + 1, z) == Kind.AIR) w.put(x, y + 1, z, Kind.GRAVEL);
            } else if ((k -= pillars) < 0) for (int b = y; w.kind(x, b, z) == Kind.AIR; b++) w.put(x, b, z, Kind.STONE);
            else if ((k -= pits) < 0) {
                int deep = 1 + r.nextInt(6), size = r.nextInt(3);
                w.fill(x, Math.max(2, y - deep), z, Math.min(X - 3, x + size), y - 1, Math.min(Z - 3, z + size), Kind.AIR);
            } else if ((k -= pools) < 0) {
                int size = 1 + r.nextInt(2);
                for (int a = x; a <= Math.min(X - 3, x + size); a++)
                    for (int b = z; b <= Math.min(Z - 3, z + size); b++) if (w.kind(a, y - 1, b).full() && w.kind(a, y - 2, b).full()) w.put(a, y - 1, b, pool);
            } else if ((k -= webs) < 0) w.put(x, y, z, Kind.COBWEB);
            else if ((k -= fences) < 0) w.put(x, y, z, Kind.FENCE);
            else w.put(x, y, z, Kind.CACTUS);
        }
    }

    /** Puts the start somewhere with room to walk and the goal somewhere that can be reached from it. */
    private static boolean place(SimWorld w, Random r) {
        Oracle o = new Oracle(w.snapshot(), PlanRequest.Options.DEFAULT, Set.of());
        for (int i = 0; i < 400; i++) {
            int x = 2 + r.nextInt(X - 4), y = 2 + r.nextInt(Y - 4), z = 2 + r.nextInt(Z - 4);
            if (!o.standable(x, y, z)) continue;
            Point c = o.center(w.index(x, y, z));
            Oracle.Field f = o.must(c);
            if (f.order.size() < 60) continue;
            Point s = c;
            // Often not in the middle of the cell, as after a stop in the game.
            if (r.nextBoolean()) s = new Point(c.x() + r.nextDouble() - 0.5, c.y(), c.z() + r.nextDouble() - 0.5);
            if (!w.free(s.x() - 0.3, s.y() + 0.001, s.z() - 0.3, s.x() + 0.3, s.y() + 1.8, s.z() + 0.3) || !PathCheck.support(w, s.x(), s.y(), s.z(), 0.01)) s = c;
            w.start = s;
            w.goal = o.center(f.order.get(f.order.size() / 3 + r.nextInt(f.order.size() - f.order.size() / 3)));
            return true;
        }
        return false;
    }

    /** One run in the cave: even runs walk to the goal, odd ones mine. */
    public static SimRun.Setup setup(SimWorld w, long seed, double walkSpeed, boolean busy) {
        SimRun.Setup s = new SimRun.Setup(w).with(walkSpeed, busy);
        s.seed = seed;
        s.mine = mines(seed, walkSpeed, busy);
        s.maxTicks = 900;
        if (seed % 5 == 0) {
            Pos b = w.goal.block();
            s.walkers = java.util.List.of(new SimRun.Walker(b.center(), w.start, 0.15));
        }
        // Whether everything can be reached is known from the start only; a drop may lead away from the goal.
        return s;
    }

    static boolean mines(long seed, double walkSpeed, boolean busy) {
        return ((seed + Math.round(walkSpeed * 10) / 2 + (busy ? 1 : 0)) & 1) == 1;
    }
}
