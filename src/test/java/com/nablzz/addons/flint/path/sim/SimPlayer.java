package com.nablzz.addons.flint.path.sim;

import com.nablzz.addons.flint.path.Controls;
import com.nablzz.addons.flint.path.PlayerState;
import com.nablzz.addons.flint.path.Point;
import com.nablzz.addons.flint.path.Pos;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * One player moved exactly as the 26.3 client moves its own player: the order of steps, the float constants and the
 * epsilons come from the decompiled LocalPlayer.aiStep, LivingEntity.aiStep/travel and Entity.move. Not covered: ice and
 * slime, climbing, flying, swimming pose, flowing water, potion effects.
 */
public final class SimPlayer {
    private static final double HALF = 0.6F / 2;
    private static final double TALL = 1.8F, CROUCH = 1.5F;
    private static final float STEP = 0.6F;
    private static final float[] SIN = new float[65536];

    static {
        for (int i = 0; i < SIN.length; i++) SIN[i] = (float) Math.sin(i / 10430.378350470453);
    }

    public double x, y, z, vx, vy, vz;
    public float yaw;
    public double walkSpeed = 0.1;
    public boolean onGround, sprinting, crouching, collided, minorCollision;
    /** Blocks fallen since last on the ground or in water. */
    public double fallDistance;
    /** Fluid height above the feet. */
    public double water, lava;
    /** Fall damage height of the last landing this tick, else 0. */
    public double landed;

    private double height = TALL;
    private boolean sneakKey, jumpKey, stuck;
    private float xxa, zza;
    private int jumpDelay;
    private Pos support;
    private final List<double[]> boxes = new ArrayList<>();

    public SimPlayer(Point feet, float yaw) {
        x = feet.x();
        y = feet.y();
        z = feet.z();
        this.yaw = yaw;
    }

    public SimPlayer(SimPlayer o) {
        x = o.x;
        y = o.y;
        z = o.z;
        vx = o.vx;
        vy = o.vy;
        vz = o.vz;
        yaw = o.yaw;
        walkSpeed = o.walkSpeed;
        onGround = o.onGround;
        sprinting = o.sprinting;
        crouching = o.crouching;
        collided = o.collided;
        minorCollision = o.minorCollision;
        fallDistance = o.fallDistance;
        water = o.water;
        lava = o.lava;
        height = o.height;
        sneakKey = o.sneakKey;
        jumpKey = o.jumpKey;
        stuck = o.stuck;
        jumpDelay = o.jumpDelay;
        support = o.support;
    }

    public Point feet() {
        return new Point(x, y, z);
    }

    public Point eye() {
        return new Point(x, y + (crouching ? 1.27F : 1.62F), z);
    }

    public PlayerState state() {
        return new PlayerState(feet(), vx, vy, vz, yaw, onGround, collided, water > 0 || lava > 0, walkSpeed);
    }

    /** One game tick with the keys held. */
    public void tick(SimBlocks w, Controls c) {
        landed = 0;
        fluids(w);

        // LocalPlayer.aiStep. Crouching follows the sneak key of the tick before.
        crouching = fits(w, CROUCH) && (sneakKey || !fits(w, TALL));
        sneakKey = c.sneak();
        jumpKey = c.jump();
        pushOut(w, x - HALF * 2 * 0.35, z + HALF * 2 * 0.35);
        pushOut(w, x - HALF * 2 * 0.35, z - HALF * 2 * 0.35);
        pushOut(w, x + HALF * 2 * 0.35, z - HALF * 2 * 0.35);
        pushOut(w, x + HALF * 2 * 0.35, z + HALF * 2 * 0.35);
        boolean forward = c.forward() && !c.back();
        boolean shallow = water > 0;
        if (!sprinting && forward && !shallow && !crouching && c.sprint()) sprinting = true;
        if (sprinting && (shallow || !forward || collided && !minorCollision)) sprinting = false;

        // LivingEntity.aiStep
        if (jumpDelay > 0) jumpDelay--;
        if (vx * vx + vz * vz < 9.0E-6) vx = vz = 0;
        if (Math.abs(vy) < 0.003) vy = 0;
        input(c);
        if (jumpKey) {
            double deep = onGround ? 0.4 : 0;
            if (water > deep || lava > deep) {
                if (water > deep) vy += 0.04F;
                if (lava > deep) vy += 0.04F;
            } else if (onGround && jumpDelay == 0) {
                vy = Math.max(0.42F, vy);
                if (sprinting) {
                    float a = yaw * (float) (Math.PI / 180.0);
                    vx += -sin(a) * 0.2;
                    vz += cos(a) * 0.2;
                }
                jumpDelay = 10;
            }
        } else jumpDelay = 0;
        double before = y;
        if (water > 0) travelWater(w);
        else if (lava > 0) travelLava(w);
        else travelAir(w);

        // Entity.applyEffectsFromBlocks
        if (y < before) fallDistance += before - y;
        if (insideWeb(w)) {
            stuck = true;
            fallDistance = 0;
        }
        if (water > 0) fallDistance = 0;
        if (onGround) {
            landed = fallDistance;
            fallDistance = 0;
        }
        height = fits(w, TALL) && !(sneakKey) ? TALL : fits(w, CROUCH) ? CROUCH : height;
    }

    private void input(Controls c) {
        float f = c.forward() == c.back() ? 0 : c.forward() ? 1 : -1;
        float l = c.left() == c.right() ? 0 : c.left() ? 1 : -1;
        xxa = zza = 0;
        if (f == 0 && l == 0) return;
        float n = (float) Math.sqrt(l * l + f * f);
        l /= n;
        f /= n;
        float scale = 0.98F * (crouching ? 0.3F : 1);
        l *= scale;
        f *= scale;
        // LocalPlayer.modifyInputSpeedForSquareMovement: diagonal walking uses the corner of the key square.
        float len = (float) Math.sqrt(l * l + f * f);
        float dl = l * (1 / len), df = f * (1 / len);
        float al = Math.abs(dl), af = Math.abs(df);
        float tan = af > al ? al / af : af / al;
        float m = Math.min(len * (float) Math.sqrt(1 + tan * tan), 1);
        xxa = dl * m;
        zza = df * m;
    }

    private float speed() {
        double s = walkSpeed;
        if (sprinting) s *= 1 + 0.3F;
        return (float) s;
    }

    private void accelerate(float speed) {
        double len = (double) xxa * xxa + (double) zza * zza;
        if (len < 1.0E-7) return;
        double sx = xxa, sz = zza;
        if (len > 1) {
            double r = Math.sqrt(len);
            sx /= r;
            sz /= r;
        }
        sx *= speed;
        sz *= speed;
        float a = yaw * (float) (Math.PI / 180.0);
        float s = sin(a), co = cos(a);
        vx += sx * co - sz * s;
        vz += sz * co + sx * s;
    }

    private void travelAir(SimBlocks w) {
        float friction = onGround ? 0.6F : 1.0F;
        // Block friction 0.6 is not above 0.6 as a double, except that 0.6F is.
        accelerate(onGround ? (friction > 0.6 ? speed() * (0.21600002F / (friction * friction * friction)) : speed())
                : sprinting ? 0.025999999F : 0.02F);
        move(w);
        vy = (vy - 0.08) * 0.98F;
        float drag = friction * 0.91F;
        vx *= drag;
        vz *= drag;
    }

    private void travelWater(SimBlocks w) {
        boolean falling = vy <= 0;
        double old = y;
        float slow = sprinting ? 0.9F : 0.8F;
        accelerate(0.02F);
        move(w);
        vx *= slow;
        vz *= slow;
        vy *= 0.8F;
        sink(falling);
        climbOut(w, old);
    }

    private void travelLava(SimBlocks w) {
        boolean falling = vy <= 0;
        double old = y;
        accelerate(0.02F);
        move(w);
        vx *= 0.5;
        vz *= 0.5;
        if (lava > 0.4) vy *= 0.5;
        else {
            vy *= 0.8F;
            sink(falling);
        }
        vy -= 0.08 / 4;
        climbOut(w, old);
    }

    private void sink(boolean falling) {
        if (sprinting) return;
        double g = 0.08 / 16;
        vy = falling && Math.abs(vy - 0.005) >= 0.003 && Math.abs(vy - g) < 0.003 ? -0.003 : vy - g;
    }

    private void climbOut(SimBlocks w, double old) {
        if (!jumpKey || !collided) return;
        double nx = x + vx, ny = y + vy + 0.6F - y + old, nz = z + vz;
        if (w.free(nx - HALF, ny, nz - HALF, nx + HALF, ny + height, nz + HALF) && !touches(w, nx, ny, nz, Kind.WATER) && !touches(w, nx, ny, nz, Kind.LAVA))
            vy = 0.3F;
    }

    /** Entity.move */
    private void move(SimBlocks w) {
        double dx = vx, dy = vy, dz = vz;
        if (stuck) {
            dx *= 0.25;
            dy *= 0.05F;
            dz *= 0.25;
            stuck = false;
            vx = vy = vz = 0;
        }
        if (sneakKey && dy <= 0 && (onGround || fallDistance < STEP && !canFall(w, 0, 0, STEP - fallDistance))) {
            double sx = Math.signum(dx) * 0.05, sz = Math.signum(dz) * 0.05;
            while (dx != 0 && canFall(w, dx, 0, STEP)) dx = Math.abs(dx) <= 0.05 ? 0 : dx - sx;
            while (dz != 0 && canFall(w, 0, dz, STEP)) dz = Math.abs(dz) <= 0.05 ? 0 : dz - sz;
            while (dx != 0 && dz != 0 && canFall(w, dx, dz, STEP)) {
                dx = Math.abs(dx) <= 0.05 ? 0 : dx - sx;
                dz = Math.abs(dz) <= 0.05 ? 0 : dz - sz;
            }
        }
        double[] m = collide(w, dx, dy, dz);
        double len = m[0] * m[0] + m[1] * m[1] + m[2] * m[2];
        if (len > 1.0E-7 || dx * dx + dy * dy + dz * dz - len < 1.0E-7) {
            x += m[0];
            y += m[1];
            z += m[2];
        }
        boolean cx = Math.abs(dx - m[0]) >= 1.0E-5F, cz = Math.abs(dz - m[2]) >= 1.0E-5F;
        collided = cx || cz;
        boolean vertical = dy != m[1];
        onGround = vertical && dy < 0;
        support = onGround ? support(w, m) : null;
        minorCollision = collided && minor(m);
        if (cx) vx = 0;
        if (cz) vz = 0;
        if (vertical) vy = 0;
        float factor = blockFactor(w);
        vx *= factor;
        vz *= factor;
    }

    private boolean minor(double[] m) {
        float a = yaw * (float) (Math.PI / 180.0);
        double s = sin(a), c = cos(a);
        double gx = xxa * c - zza * s, gz = zza * c + xxa * s;
        double l = gx * gx + gz * gz, k = m[0] * m[0] + m[2] * m[2];
        return !(l < 1.0E-5F) && !(k < 1.0E-5F) && Math.acos((gx * m[0] + gz * m[2]) / Math.sqrt(l * k)) < 0.13962634F;
    }

    private float blockFactor(SimBlocks w) {
        Kind here = w.kind(floor(x), floor(y), floor(z));
        if (here == Kind.SOUL_SAND) return 0.4F;
        if (here == Kind.WATER) return 1;
        int bx = support != null ? support.x() : floor(x), bz = support != null ? support.z() : floor(z);
        return w.kind(bx, floor(y - 0.500001F), bz) == Kind.SOUL_SAND ? 0.4F : 1;
    }

    private Pos support(SimBlocks w, double[] m) {
        Pos p = support(w, x, z);
        return p != null ? p : support(w, x - m[0], z - m[2]);
    }

    private Pos support(SimBlocks w, double px, double pz) {
        Pos best = null;
        double bd = Double.MAX_VALUE;
        for (int by = floor(y - 1.0E-6) - 1; by <= floor(y); by++)
            for (int bz = floor(pz - HALF); bz <= floor(pz + HALF); bz++)
                for (int bx = floor(px - HALF); bx <= floor(px + HALF); bx++)
                    for (double[] s : w.shape(bx, by, bz)) {
                        if (!(bx + s[3] > px - HALF && bx + s[0] < px + HALF && bz + s[5] > pz - HALF && bz + s[2] < pz + HALF
                                && by + s[4] > y - 1.0E-6 && by + s[1] < y)) continue;
                        double d = sq(bx + 0.5 - x) + sq(by + 0.5 - y) + sq(bz + 0.5 - z);
                        if (d <= bd) {
                            bd = d;
                            best = new Pos(bx, by, bz);
                        }
                    }
        return best;
    }

    /** Entity.collide: y first, then the longer sideways axis, then a try at every step height up to 0.6. */
    private double[] collide(SimBlocks w, double dx, double dy, double dz) {
        double[] box = {x - HALF, y, z - HALF, x + HALF, y + height, z + HALF};
        boxes.clear();
        w.collect(Math.min(box[0], box[0] + dx) - 1e-7, Math.min(box[1], box[1] + dy) - 1e-5, Math.min(box[2], box[2] + dz) - 1e-7,
                Math.max(box[3], box[3] + dx) + 1e-7, Math.max(box[4], box[4] + dy) + STEP + 1e-7, Math.max(box[5], box[5] + dz) + 1e-7, boxes);
        double[] m = slide(boxes, box, dx, dy, dz);
        boolean down = dy != m[1] && dy < 0;
        if ((down || onGround) && (dx != m[0] || dz != m[2])) {
            double lift = down ? m[1] : 0;
            double[] ground = {box[0], box[1] + lift, box[2], box[3], box[4] + lift, box[5]};
            // Vanilla collects the blocks for the step from the box grown by the movement and the step height.
            double gx0 = ground[0] + Math.min(dx, 0), gx1 = ground[3] + Math.max(dx, 0);
            double gz0 = ground[2] + Math.min(dz, 0), gz1 = ground[5] + Math.max(dz, 0);
            float[] tries = new float[boxes.size() * 2];
            int n = 0;
            for (double[] b : boxes) {
                if (!(b[3] > gx0 && b[0] < gx1 && b[5] > gz0 && b[2] < gz1 && b[4] > ground[1] - 1.0E-5F && b[1] < ground[4] + STEP)) continue;
                for (int i = 1; i <= 4; i += 3) {
                    float h = (float) (b[i] - ground[1]);
                    if (h >= 0 && h <= STEP && h != (float) m[1]) tries[n++] = h;
                }
            }
            Arrays.sort(tries, 0, n);
            for (int i = 0; i < n; i++) {
                if (i > 0 && tries[i] == tries[i - 1]) continue;
                double[] s = slide(boxes, ground, dx, tries[i], dz);
                if (s[0] * s[0] + s[2] * s[2] > m[0] * m[0] + m[2] * m[2]) {
                    s[1] += lift;
                    return s;
                }
            }
        }
        return m;
    }

    /** Entity.collideWithShapes */
    static double[] slide(List<double[]> boxes, double[] box, double dx, double dy, double dz) {
        double[] b = box.clone(), m = new double[3], d = {dx, dy, dz};
        int[] order = Math.abs(dx) < Math.abs(dz) ? new int[]{1, 2, 0} : new int[]{1, 0, 2};
        for (int a : order) {
            if (d[a] == 0) continue;
            double r = along(boxes, b, a, d[a]);
            m[a] = r;
            b[a] += r;
            b[a + 3] += r;
        }
        return m;
    }

    private static double along(List<double[]> boxes, double[] b, int a, double d) {
        int p = (a + 1) % 3, q = (a + 2) % 3;
        for (double[] o : boxes) {
            if (Math.abs(d) < 1.0E-7) return 0;
            if (!(o[p + 3] > b[p] + 1.0E-7 && o[p] < b[p + 3] - 1.0E-7 && o[q + 3] > b[q] + 1.0E-7 && o[q] < b[q + 3] - 1.0E-7)) continue;
            if (d > 0) {
                double n = o[a] - b[a + 3];
                if (n >= -1.0E-7) d = Math.min(d, n);
            } else {
                double n = o[a + 3] - b[a];
                if (n <= 1.0E-7) d = Math.max(d, n);
            }
        }
        return Math.abs(d) < 1.0E-7 ? 0 : d;
    }

    private boolean canFall(SimBlocks w, double dx, double dz, double h) {
        return w.free(x - HALF + 1e-7 + dx, y - h - 1e-7, z - HALF + 1e-7 + dz, x + HALF - 1e-7 + dx, y, z + HALF - 1e-7 + dz);
    }

    private boolean fits(SimBlocks w, double h) {
        return w.free(x - HALF + 1e-7, y + 1e-7, z - HALF + 1e-7, x + HALF - 1e-7, y + h - 1e-7, z + HALF - 1e-7);
    }

    /** LocalPlayer.moveTowardsClosestSpace: out of a block that came down on us. */
    private void pushOut(SimBlocks w, double px, double pz) {
        int bx = floor(px), bz = floor(pz);
        if (!suffocates(w, bx, bz)) return;
        double fx = px - bx, fz = pz - bz, best = Double.MAX_VALUE;
        int dir = -1;
        double[] edge = {fx, 1 - fx, fz, 1 - fz};
        int[][] step = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};
        for (int i = 0; i < 4; i++)
            if (edge[i] < best && !suffocates(w, bx + step[i][0], bz + step[i][1])) {
                best = edge[i];
                dir = i;
            }
        if (dir < 0) return;
        if (dir < 2) vx = 0.1 * step[dir][0];
        else vz = 0.1 * step[dir][1];
    }

    private boolean suffocates(SimBlocks w, int bx, int bz) {
        for (int by = floor(y + 1e-7); by <= floor(y + height - 1e-7); by++) if (w.kind(bx, by, bz).full()) return true;
        return false;
    }

    private void fluids(SimBlocks w) {
        water = lava = 0;
        double e = 0.001;
        for (int by = floor(y + e); by <= floor(y + height - e); by++)
            for (int bz = floor(z - HALF + e); bz <= floor(z + HALF - e); bz++)
                for (int bx = floor(x - HALF + e); bx <= floor(x + HALF - e); bx++) {
                    Kind k = w.kind(bx, by, bz);
                    if (!k.fluid()) continue;
                    double top = by + (w.kind(bx, by + 1, bz) == k ? 1 : 8 / 9.0);
                    if (top < y + e) continue;
                    if (k == Kind.WATER) water = Math.max(water, top - y);
                    else lava = Math.max(lava, top - y);
                }
    }

    private boolean insideWeb(SimBlocks w) {
        return touches(w, x, y, z, Kind.COBWEB);
    }

    /** The player's box at the given feet overlaps a cell of this kind. */
    private boolean touches(SimBlocks w, double px, double py, double pz, Kind k) {
        double e = 1.0E-5;
        for (int by = floor(py + e); by <= floor(py + height - e); by++)
            for (int bz = floor(pz - HALF + e); bz <= floor(pz + HALF - e); bz++)
                for (int bx = floor(px - HALF + e); bx <= floor(px + HALF - e); bx++) if (w.kind(bx, by, bz) == k) return true;
        return false;
    }

    /** What hurts the player right here, or null. Magma does not hurt when sneaking. */
    public Kind hurtBy(SimBlocks w) {
        if (touches(w, x, y, z, Kind.LAVA)) return Kind.LAVA;
        if (touches(w, x, y, z, Kind.CACTUS)) return Kind.CACTUS;
        if (onGround && !sneakKey && support != null && w.kind(support) == Kind.MAGMA) return Kind.MAGMA;
        return null;
    }

    private static double sq(double v) {
        return v * v;
    }

    private static int floor(double v) {
        return SimBlocks.floor(v);
    }

    static float sin(double i) {
        return SIN[(int) ((long) (i * 10430.378350470453) & 65535L)];
    }

    static float cos(double i) {
        return SIN[(int) ((long) (i * 10430.378350470453 + 16384.0) & 65535L)];
    }
}
