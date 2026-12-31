package com.nablzz.addons.flint.path;

/** A player body that can be run ahead of time: vanilla walking, jumping and collision, one step per tick. */
final class Body {
    private static final double GROUND_DRAG = 0.6 * 0.91, AIR_DRAG = 0.91, INPUT = 0.98;
    private static final double R = Terrain.HALF, E = 1e-7;

    double x, y, z, vx, vy, vz;
    boolean ground;
    /** Whether it ran into something in the last tick, which keeps it from sprinting in the next one. */
    boolean bumped;
    /** Whether there are cobwebs around at all, so that open tunnels need no looking for them. */
    boolean webs;
    private boolean caught;

    void set(PlayerState p, boolean caught) {
        x = p.feet().x();
        y = p.feet().y();
        z = p.feet().z();
        vx = p.vx();
        vy = p.vy();
        vz = p.vz();
        ground = p.onGround();
        bumped = false;
        this.caught = caught;
    }

    /**
     * One tick. Sneaking does not leave the edge of a block, as in the game.
     *
     * @param ix    walking direction in the world, length 0 to 1
     * @param boost direction of the extra push of a sprint jump, or null
     */
    void step(Terrain t, double ix, double iz, boolean sprint, boolean sneak, boolean jump, double[] boost, double walkSpeed) {
        if (jump && ground) {
            vy = 0.42;
            if (boost != null) {
                vx += boost[0] * 0.2;
                vz += boost[1] * 0.2;
            }
        }
        double fromX = x, fromZ = z, push = ground ? groundPush(walkSpeed, sprint) : airPush(sprint);
        vx += ix * push;
        vz += iz * push;
        double drag = ground ? GROUND_DRAG : AIR_DRAG;
        if (caught) {
            vx *= 0.25;
            vy *= 0.05;
            vz *= 0.25;
            move(t);
            vx = vy = vz = 0;
        } else if (sneak && ground && !jump) {
            // only this step is cut short: the speed stays, and carries the body on when sneaking ends
            double wantX = vx, wantZ = vz;
            keepOn(t);
            double cutX = vx, cutZ = vz;
            move(t);
            if (vx == cutX) vx = wantX;
            if (vz == cutZ) vz = wantZ;
        } else {
            move(t);
        }
        bumped &= !glancing(ix, iz, x - fromX, z - fromZ);
        vx *= drag;
        vz *= drag;
        vy = (vy - 0.08) * 0.98;
        caught = webs && inWeb(t);
    }

    /** Whether a body pushed one way and moved another only brushed along something, which does not end a sprint. */
    static boolean glancing(double ix, double iz, double dx, double dz) {
        double len = Math.hypot(ix, iz) * Math.hypot(dx, dz);
        return len > 1e-5 && (ix * dx + iz * dz) / len > Math.cos(Math.toRadians(8));
    }

    /** Whether the body touches something like a cobweb, which holds on to it. */
    boolean inWeb(Terrain t) {
        for (int cx = Terrain.floor(x - R + E); cx <= Terrain.floor(x + R - E); cx++)
            for (int cz = Terrain.floor(z - R + E); cz <= Terrain.floor(z + R - E); cz++)
                for (int cy = Terrain.floor(y + E); cy < y + Terrain.TALL - E; cy++) if (t.web(cx, cy, cz)) return true;
        return false;
    }

    private void keepOn(Terrain t) {
        while (vx != 0 && !floorAt(t, x + vx, z)) vx = shrink(vx);
        while (vz != 0 && !floorAt(t, x, z + vz)) vz = shrink(vz);
        while (vx != 0 && vz != 0 && !floorAt(t, x + vx, z + vz)) {
            vx = shrink(vx);
            vz = shrink(vz);
        }
    }

    private static double shrink(double v) {
        return Math.abs(v) < 0.05 ? 0 : v - Math.copySign(0.05, v);
    }

    /** Share of the full push that the keys give: diagonals reach into the corner of a square, up to the full push. */
    static double input(boolean diagonal, boolean sneak) {
        double straight = INPUT * (sneak ? 0.3 : 1);
        return diagonal ? Math.min(1, straight * Math.sqrt(2)) : straight;
    }

    static double groundPush(double walkSpeed, boolean sprint) {
        return walkSpeed * (sprint ? 1.3 : 1);
    }

    private static double airPush(boolean sprint) {
        return sprint ? 0.026 : 0.02;
    }

    /** Blocks per tick reached on flat ground. */
    static double topSpeed(double walkSpeed, boolean sprint) {
        return groundPush(walkSpeed, sprint) * INPUT / (1 - GROUND_DRAG);
    }

    private void move(Terrain t) {
        double wantY = vy, sx = x, sy = y, sz = z;
        y += clipY(t, vy);
        boolean landed = wantY < 0 && y - sy > wantY + E;
        double mx = vx, mz = vz;
        slide(t, mx, mz);
        boolean hit = Math.abs(x - sx - mx) > E || Math.abs(z - sz - mz) > E;
        if (hit && (landed || ground)) {
            // try again from up to 0.6 above the feet, as the game does for slabs, at the start of a jump and in the
            // first tick of a fall, which lifts a body that is still moving back out of a hole
            double ax = x, az = z, ay = y;
            x = sx;
            y = landed ? y : sy;
            z = sz;
            double feet = y;
            y += clipY(t, Terrain.STEP);
            slide(t, mx, mz);
            if (Math.hypot(x - sx, z - sz) > Math.hypot(ax - sx, az - sz) + E) {
                y += clipY(t, feet - y);
                hit = Math.abs(x - sx - mx) > E || Math.abs(z - sz - mz) > E;
            } else {
                x = ax;
                y = ay;
                z = az;
            }
        }
        bumped = hit;
        if (Math.abs(x - sx - mx) > E) vx = 0;
        if (Math.abs(z - sz - mz) > E) vz = 0;
        if (Math.abs(y - sy - wantY) > E) vy = 0;
        ground = wantY < 0 && Math.abs(y - sy - wantY) > E;
    }

    private void slide(Terrain t, double mx, double mz) {
        if (Math.abs(mx) < Math.abs(mz)) {
            z += clipSide(t, mz, false);
            x += clipSide(t, mx, true);
        } else {
            x += clipSide(t, mx, true);
            z += clipSide(t, mz, false);
        }
    }

    private double clipY(Terrain t, double d) {
        double edge = d > 0 ? y + Terrain.TALL : y;
        int from = Terrain.floor(Math.min(edge, edge + d)) - 1, to = Terrain.floor(Math.max(edge, edge + d));
        for (int cx = Terrain.floor(x - R + E); cx <= Terrain.floor(x + R - E); cx++)
            for (int cz = Terrain.floor(z - R + E); cz <= Terrain.floor(z + R - E); cz++)
                for (int cy = from; cy <= to; cy++) {
                    double box = t.box(cx, cy, cz);
                    if (box == 0) continue;
                    if (d > 0 && cy >= edge - E) d = Math.min(d, cy - edge);
                    else if (d < 0 && cy + box <= edge + E) d = Math.max(d, cy + box - edge);
                }
        return d;
    }

    private double clipSide(Terrain t, double d, boolean alongX) {
        if (d == 0) return 0;
        double a = alongX ? x : z, b = alongX ? z : x, edge = d > 0 ? a + R : a - R;
        int step = d > 0 ? 1 : -1;
        int from = Terrain.floor(edge - step * E * 2), to = Terrain.floor(edge + d);
        for (int ca = from; step > 0 ? ca <= to : ca >= to; ca += step) {
            double near = d > 0 ? ca - edge : ca + 1 - edge;
            if (near * step < -E * 4) continue;
            for (int cb = Terrain.floor(b - R + E); cb <= Terrain.floor(b + R - E); cb++)
                for (int cy = Terrain.floor(y + E) - 1; cy < y + Terrain.TALL - E; cy++) {
                    double box = alongX ? t.box(ca, cy, cb) : t.box(cb, cy, ca);
                    if (box > 0 && cy + box > y + E) return near * step < d * step ? Math.max(0, near * step) * step : d;
                }
        }
        return d;
    }

    /** Whether the body is in lava, water, fire and the like, or stands on something harmful. */
    boolean harmed(Terrain t) {
        double r = R + 0.06;
        for (int cx = Terrain.floor(x - r); cx <= Terrain.floor(x + r); cx++)
            for (int cz = Terrain.floor(z - r); cz <= Terrain.floor(z + r); cz++)
                for (int cy = Terrain.floor(y - (ground ? 0.05 : 0)); cy < y + Terrain.TALL + 0.06; cy++) {
                    // a fluid level with the floor is not touched
                    boolean fluid = t.grid.type(cx, cy, cz) == NavGrid.FLUID;
                    if (fluid ? cy > y - 0.95 : t.grid.hazard(cx, cy, cz)) return true;
                }
        return false;
    }

    /** Whether there is a floor right under a square of this half width. */
    boolean supported(Terrain t, double r) {
        return floorUnder(t, x, z, r);
    }

    private boolean floorAt(Terrain t, double px, double pz) {
        return floorUnder(t, px, pz, R - E);
    }

    private boolean floorUnder(Terrain t, double px, double pz, double r) {
        for (int cx = Terrain.floor(px - r); cx <= Terrain.floor(px + r); cx++)
            for (int cz = Terrain.floor(pz - r); cz <= Terrain.floor(pz + r); cz++)
                for (int cy = Terrain.floor(y - 0.7) - 1; cy <= Terrain.floor(y); cy++) {
                    double box = t.box(cx, cy, cz);
                    if (box > 0 && cy + box <= y + 0.01 && cy + box >= y - 0.65) return true;
                }
        return false;
    }
}
