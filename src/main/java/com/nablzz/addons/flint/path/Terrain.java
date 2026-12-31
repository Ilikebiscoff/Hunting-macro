package com.nablzz.addons.flint.path;

/**
 * What the blocks of a {@link NavGrid} mean for a body 0.6 wide and 1.8 tall.
 *
 * <p>A <em>foot cell</em> is the cell the feet are in: a LOW block itself (feet on its top), or an AIR cell above a
 * SOLID block.
 */
final class Terrain {
    static final double HALF = 0.3, TALL = 1.8, EYE = 1.62;
    /** Highest rise walked up without a jump, and highest rise a jump gets us onto with a little to spare. */
    static final double STEP = 0.6, JUMP = 1.2;
    private static final double EPS = 1e-4;

    final NavGrid grid;

    Terrain(NavGrid grid) {
        this.grid = grid;
    }

    static int floor(double v) {
        return (int) Math.floor(v);
    }

    /** Height of the collision box inside the cell, 0 when there is none. Unknown cells are full blocks. */
    double box(int x, int y, int z) {
        return switch (grid.type(x, y, z)) {
            case NavGrid.AIR, NavGrid.FLUID -> 0;
            case NavGrid.UNKNOWN -> 1;
            default -> grid.top(x, y, z);
        };
    }

    /** True when a body can be in this column between the two heights: nothing solid, wet, harmful or unknown. */
    boolean free(int x, int z, double from, double to) {
        int low = floor(from + EPS);
        for (int y = low; y < to - EPS; y++) {
            byte t = grid.type(x, y, z);
            if (t == NavGrid.UNKNOWN || t == NavGrid.FLUID || grid.hazard(x, y, z)) return false;
            if (t != NavGrid.AIR && y + grid.top(x, y, z) > from + EPS) return false;
        }
        return grid.type(x, low - 1, z) != NavGrid.TALL || low - 1 + grid.top(x, low - 1, z) <= from + EPS;
    }

    /** Something like a cobweb: open, but slows the whole body, falling included. */
    boolean web(int x, int y, int z) {
        return grid.type(x, y, z) == NavGrid.AIR && grid.slow(x, y, z);
    }

    /** A floor that hurts; lava level with the floor only does so to a body that falls in. */
    boolean burns(int x, int y, int z) {
        return grid.hazard(x, y, z) && grid.type(x, y, z) != NavGrid.FLUID;
    }

    /** Height of the feet when standing in this foot cell, or NaN when that is not possible. */
    double stand(int x, int y, int z) {
        byte t = grid.type(x, y, z);
        double h;
        if (t == NavGrid.LOW) {
            if (grid.hazard(x, y, z)) return Double.NaN;
            h = y + grid.top(x, y, z);
        } else if (t == NavGrid.AIR && grid.type(x, y - 1, z) == NavGrid.SOLID && !grid.hazard(x, y - 1, z)) {
            h = y - 1 + grid.top(x, y - 1, z);
        } else {
            return Double.NaN;
        }
        return free(x, z, h, h + TALL) ? h : Double.NaN;
    }

    /** The highest standing height in this column between the two heights, or NaN. */
    double standBetween(int x, int z, double from, double to) {
        for (int y = floor(to + EPS) + 1; y >= floor(from); y--) {
            double h = stand(x, y, z);
            if (h >= from - EPS && h <= to + EPS) return h;
        }
        return Double.NaN;
    }

    /** How far a body at this height falls in a column: 0 when blocked, infinite into harm or deeper than {@code max}. */
    double fall(int x, int z, double h, int max) {
        for (int y = floor(h + EPS); y >= floor(h - max - EPS) - 1; y--) {
            if (grid.hazard(x, y, z)) return Double.POSITIVE_INFINITY;
            byte t = grid.type(x, y, z);
            if (t == NavGrid.FLUID || t == NavGrid.UNKNOWN) return Double.POSITIVE_INFINITY;
            if (t != NavGrid.AIR) {
                double depth = Math.max(0, h - y - grid.top(x, y, z));
                return depth > max + EPS ? Double.POSITIVE_INFINITY : depth;
            }
        }
        return Double.POSITIVE_INFINITY;
    }

    @FunctionalInterface
    interface CellTest {
        boolean ok(int x, int z);
    }

    /** Tests every column that an axis-aligned square of half width {@code r} touches while its middle moves from a to b. */
    static boolean sweep(double ax, double az, double bx, double bz, double r, CellTest test) {
        double dx = bx - ax, dz = bz - az;
        int step = dx >= 0 ? 1 : -1;
        int first = floor(ax - step * r + step * EPS), last = floor(bx + step * r - step * EPS);
        for (int x = first; step > 0 ? x <= last : x >= last; x += step) {
            double t0 = 0, t1 = 1;
            if (Math.abs(dx) > 1e-9) {
                double p = (x - r - ax) / dx, q = (x + 1 + r - ax) / dx;
                t0 = Math.clamp(Math.min(p, q), 0, 1);
                t1 = Math.clamp(Math.max(p, q), 0, 1);
            }
            double z0 = az + dz * t0, z1 = az + dz * t1;
            int lo = floor(Math.min(z0, z1) - r + EPS), hi = floor(Math.max(z0, z1) + r - EPS);
            for (int z = lo; z <= hi; z++) if (!test.ok(x, z)) return false;
        }
        return true;
    }

    /** Whether a look ray gets from one point to another; cobwebs stop it, the last cell (the target) does not. */
    boolean sees(double ax, double ay, double az, double bx, double by, double bz, int tx, int ty, int tz) {
        double dx = bx - ax, dy = by - ay, dz = bz - az;
        int x = floor(ax), y = floor(ay), z = floor(az);
        int sx = dx > 0 ? 1 : -1, sy = dy > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
        double ix = dx == 0 ? 1e30 : Math.abs(1 / dx), iy = dy == 0 ? 1e30 : Math.abs(1 / dy);
        double iz = dz == 0 ? 1e30 : Math.abs(1 / dz);
        double nx = (dx > 0 ? x + 1 - ax : ax - x) * ix, ny = (dy > 0 ? y + 1 - ay : ay - y) * iy;
        double nz = (dz > 0 ? z + 1 - az : az - z) * iz;
        double t = 0;
        while (x != tx || y != ty || z != tz) {
            double next = Math.min(nx, Math.min(ny, nz));
            double box = box(x, y, z);
            // the box fills the cell from its bottom up: hit when the lowest point of the ray in the cell is below its top
            if (box > 0 && Math.min(ay + dy * t, ay + dy * Math.min(next, 1)) - y < box || web(x, y, z)) return false;
            if (next > 1 + 1e-9) return false;
            t = next;
            if (nx <= ny && nx <= nz) {
                x += sx;
                nx += ix;
            } else if (ny <= nz) {
                y += sy;
                ny += iy;
            } else {
                z += sz;
                nz += iz;
            }
        }
        return true;
    }
}
