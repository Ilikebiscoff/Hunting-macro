package com.nablzz.addons.flint.path.sim;

import com.nablzz.addons.flint.path.NavGrid;
import com.nablzz.addons.flint.path.Point;
import com.nablzz.addons.flint.path.Pos;

import java.util.Arrays;
import java.util.List;

/** Blocks in a box. This class has no way to change them, so a copy of it is an immutable snapshot. */
public class SimBlocks implements NavGrid {
    /** minX, minY, minZ, maxX, maxY, maxZ inside the cell. */
    private static final double[][] NONE = {};
    private static final double[][] FULL = {{0, 0, 0, 1, 1, 1}};
    private static final double[][][] SHAPES = new double[Kind.ALL.length][][];
    private static final double[][][] FENCES = new double[16][][];

    static {
        Arrays.fill(SHAPES, NONE);
        for (Kind k : Kind.ALL) if (k.full()) SHAPES[k.ordinal()] = FULL;
        double[] low = {0, 0, 0, 1, 0.5, 1};
        SHAPES[Kind.SLAB.ordinal()] = new double[][]{low};
        SHAPES[Kind.STAIR_E.ordinal()] = new double[][]{low, {0.5, 0.5, 0, 1, 1, 1}};
        SHAPES[Kind.STAIR_W.ordinal()] = new double[][]{low, {0, 0.5, 0, 0.5, 1, 1}};
        SHAPES[Kind.STAIR_S.ordinal()] = new double[][]{low, {0, 0.5, 0.5, 1, 1, 1}};
        SHAPES[Kind.STAIR_N.ordinal()] = new double[][]{low, {0, 0.5, 0, 1, 1, 0.5}};
        SHAPES[Kind.CACTUS.ordinal()] = new double[][]{{0.0625, 0, 0.0625, 0.9375, 0.9375, 0.9375}};
        SHAPES[Kind.SOUL_SAND.ordinal()] = new double[][]{{0, 0, 0, 1, 0.875, 1}};
        for (int m = 0; m < 16; m++) {
            double a = 0.375, b = 0.625;
            java.util.ArrayList<double[]> l = new java.util.ArrayList<>();
            l.add(new double[]{a, 0, a, b, 1.5, b});
            if ((m & 1) != 0) l.add(new double[]{b, 0, a, 1, 1.5, b});
            if ((m & 2) != 0) l.add(new double[]{0, 0, a, a, 1.5, b});
            if ((m & 4) != 0) l.add(new double[]{a, 0, b, b, 1.5, 1});
            if ((m & 8) != 0) l.add(new double[]{a, 0, 0, b, 1.5, a});
            FENCES[m] = l.toArray(new double[0][]);
        }
    }

    public final int minX, minY, minZ, sizeX, sizeY, sizeZ;
    protected final byte[] cells;

    protected SimBlocks(int minX, int minY, int minZ, int sizeX, int sizeY, int sizeZ, byte[] cells) {
        this.minX = minX;
        this.minY = minY;
        this.minZ = minZ;
        this.sizeX = sizeX;
        this.sizeY = sizeY;
        this.sizeZ = sizeZ;
        this.cells = cells;
    }

    protected final int index(int x, int y, int z) {
        int a = x - minX, b = y - minY, c = z - minZ;
        if (a < 0 || b < 0 || c < 0 || a >= sizeX || b >= sizeY || c >= sizeZ) return -1;
        return (b * sizeZ + c) * sizeX + a;
    }

    public final boolean inside(int x, int y, int z) {
        return index(x, y, z) >= 0;
    }

    public final Kind kind(int x, int y, int z) {
        int i = index(x, y, z);
        return i < 0 ? Kind.UNKNOWN : Kind.ALL[cells[i]];
    }

    public final Kind kind(Pos p) {
        return kind(p.x(), p.y(), p.z());
    }

    @Override
    public final byte type(int x, int y, int z) {
        return kind(x, y, z).type;
    }

    @Override
    public final double top(int x, int y, int z) {
        Kind k = kind(x, y, z);
        return k == Kind.UNKNOWN ? 0 : k.top;
    }

    @Override
    public final boolean gravel(int x, int y, int z) {
        return kind(x, y, z) == Kind.GRAVEL;
    }

    @Override
    public final boolean hazard(int x, int y, int z) {
        return kind(x, y, z).hazard();
    }

    @Override
    public final boolean slow(int x, int y, int z) {
        return kind(x, y, z).slow();
    }

    /** Collision boxes of the cell. Outside the known blocks everything is solid. */
    public final double[][] shape(int x, int y, int z) {
        Kind k = kind(x, y, z);
        if (k != Kind.FENCE) return SHAPES[k.ordinal()];
        return FENCES[(joins(x + 1, y, z) ? 1 : 0) | (joins(x - 1, y, z) ? 2 : 0) | (joins(x, y, z + 1) ? 4 : 0) | (joins(x, y, z - 1) ? 8 : 0)];
    }

    private boolean joins(int x, int y, int z) {
        Kind k = kind(x, y, z);
        return k.full() || k == Kind.FENCE;
    }

    /** Adds every collision box touching the given box to {@code out}, in world coordinates. */
    public final void collect(double x0, double y0, double z0, double x1, double y1, double z1, List<double[]> out) {
        int ax = floor(x0 - 1e-6), bx = floor(x1 + 1e-6), ay = floor(y0 - 1e-6) - 1, by = floor(y1 + 1e-6), az = floor(z0 - 1e-6), bz = floor(z1 + 1e-6);
        for (int y = ay; y <= by; y++)
            for (int z = az; z <= bz; z++)
                for (int x = ax; x <= bx; x++)
                    for (double[] s : shape(x, y, z)) {
                        if (x + s[3] > x0 && x + s[0] < x1 && y + s[4] > y0 && y + s[1] < y1 && z + s[5] > z0 && z + s[2] < z1)
                            out.add(new double[]{x + s[0], y + s[1], z + s[2], x + s[3], y + s[4], z + s[5]});
                    }
    }

    /** True when nothing solid overlaps the box. */
    public final boolean free(double x0, double y0, double z0, double x1, double y1, double z1) {
        for (int y = floor(y0) - 1; y <= floor(y1); y++)
            for (int z = floor(z0); z <= floor(z1); z++)
                for (int x = floor(x0); x <= floor(x1); x++)
                    for (double[] s : shape(x, y, z))
                        if (x + s[3] > x0 && x + s[0] < x1 && y + s[4] > y0 && y + s[1] < y1 && z + s[5] > z0 && z + s[2] < z1) return false;
        return true;
    }

    /** First block a look ray hits on the way from a to b, or null. Fluids do not stop it, cobwebs do. */
    public final Pos ray(Point a, Point b) {
        double dx = b.x() - a.x(), dy = b.y() - a.y(), dz = b.z() - a.z();
        int x = floor(a.x()), y = floor(a.y()), z = floor(a.z());
        int sx = dx > 0 ? 1 : -1, sy = dy > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
        double tx = next(a.x(), x, dx), ty = next(a.y(), y, dy), tz = next(a.z(), z, dz);
        double ix = dx == 0 ? 9e9 : Math.abs(1 / dx), iy = dy == 0 ? 9e9 : Math.abs(1 / dy), iz = dz == 0 ? 9e9 : Math.abs(1 / dz);
        while (true) {
            if (hit(x, y, z, a, dx, dy, dz)) return new Pos(x, y, z);
            double t = Math.min(tx, Math.min(ty, tz));
            if (t > 1) return null;
            if (tx == t) {
                x += sx;
                tx += ix;
            } else if (ty == t) {
                y += sy;
                ty += iy;
            } else {
                z += sz;
                tz += iz;
            }
        }
    }

    private boolean hit(int x, int y, int z, Point a, double dx, double dy, double dz) {
        Kind k = kind(x, y, z);
        if (k == Kind.AIR || k.fluid()) return false;
        if (k.full() || k == Kind.COBWEB) return true;
        for (double[] s : shape(x, y, z)) {
            double lo = 0, hi = 1;
            double[] o = {a.x() - x, a.y() - y, a.z() - z}, d = {dx, dy, dz};
            for (int i = 0; i < 3 && lo <= hi; i++) {
                double max = i == 1 ? Math.min(1, s[4]) : s[i + 3];
                if (Math.abs(d[i]) < 1e-12) {
                    if (o[i] < s[i] || o[i] > max) hi = -1;
                } else {
                    double t0 = (s[i] - o[i]) / d[i], t1 = (max - o[i]) / d[i];
                    lo = Math.max(lo, Math.min(t0, t1));
                    hi = Math.min(hi, Math.max(t0, t1));
                }
            }
            if (lo <= hi) return true;
        }
        return false;
    }

    private static double next(double a, int cell, double d) {
        return d == 0 ? 9e9 : d > 0 ? (cell + 1 - a) / d : (cell - a) / d;
    }

    public static int floor(double v) {
        int i = (int) v;
        return v < i ? i - 1 : i;
    }
}
