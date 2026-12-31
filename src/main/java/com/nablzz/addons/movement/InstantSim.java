package com.nablzz.addons.movement;

import com.nablzz.addons.movement.PathLine.P;
import com.nablzz.addons.mudworm.path.Cells;

/**
 * Where a right-click with Instant Transmission ends: the head moves up to 8 blocks (+1 per tuner) along the look
 * direction, stops before the first solid block, and the player is put in the middle of that block and falls to the ground.
 * Anything doubtful on the way (fluid, hazard, no ground below, something clickable) makes the whole shot invalid, so
 * a teleport that ends earlier than expected is still safe.
 */
final class InstantSim {
    static final double EYE = 1.62;
    static final int RANGE = 8;
    /** The most blocks to fall after a teleport, counted from the block the head was in (level ground = 1). */
    static final int MAX_DROP = 4;
    private static final double STEP = 0.1;

    // the flags of mudworm.path.Cell, repeated so this class stays free of Minecraft
    static final int LOADED = 1, RAYPASS = 4, COLL = 16, LOW = 32, TALL = 64, FLUID = 128, HAZARD = 256;

    /** Where the feet end up after falling, and how far the line got. */
    record Landing(P feet, double travelled) {}

    private InstantSim() {}

    static int range(int tuners) {
        return RANGE + Math.max(0, Math.min(4, tuners));
    }

    static Landing run(Cells c, P feet, float yaw, float pitch, int range) {
        double yr = Math.toRadians(yaw), pr = Math.toRadians(pitch);
        double dx = -Math.sin(yr) * Math.cos(pr), dy = -Math.sin(pr), dz = Math.cos(yr) * Math.cos(pr);
        int sx = floor(feet.x()), sy = floor(feet.y() + EYE), sz = floor(feet.z());
        int x = sx, y = sy, z = sz;
        P land = null;
        double went = 0;
        int steps = (int) Math.round(range / STEP);
        for (int i = 1; i <= steps; i++) {
            double t = i * STEP;
            int nx = floor(feet.x() + dx * t), ny = floor(feet.y() + EYE + dy * t), nz = floor(feet.z() + dz * t);
            if (nx == x && ny == y && nz == z) continue;
            int head = c.at(nx, ny, nz), above = c.at(nx, ny + 1, nz), below = c.at(nx, ny - 1, nz);
            if ((head & above & below & LOADED) == 0) return null;
            if (((head | above | below) & (HAZARD | FLUID)) != 0) return null;
            if (((head | above) & COLL) != 0) break;
            if ((head & RAYPASS) == 0) return null; // a button, sign ...
            P g = ground(c, nx, ny, nz);
            if (g == null) return null;
            x = nx;
            y = ny;
            z = nz;
            land = g;
            went = t;
        }
        if (land == null || x == sx && z == sz) return null;
        int gy = floor(land.y());
        for (int ax = -1; ax <= 1; ax++) {
            for (int az = -1; az <= 1; az++) {
                for (int ay = -1; ay <= 1; ay++) {
                    if ((c.at(x + ax, gy + ay, z + az) & HAZARD) != 0) return null;
                }
            }
        }
        return new Landing(land, went);
    }

    /** The place to stand below a block, or null when it is too deep or not good to stand on. */
    private static P ground(Cells c, int x, int y, int z) {
        for (int d = 1; d <= MAX_DROP + 1; d++) {
            int f = c.at(x, y - d, z);
            if ((f & LOADED) == 0 || (f & (HAZARD | FLUID | TALL)) != 0) return null;
            if ((f & COLL) != 0) return new P(x + 0.5, y - d + ((f & LOW) != 0 ? 0.5 : 1.0), z + 0.5);
        }
        return null;
    }

    private static int floor(double v) {
        return (int) Math.floor(v);
    }
}
