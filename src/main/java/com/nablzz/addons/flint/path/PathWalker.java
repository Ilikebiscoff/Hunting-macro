package com.nablzz.addons.flint.path;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * {@link Steering} by looking ahead: every tick it runs a {@link Body} through each key combination for a few ticks and
 * lets it roll to rest, and holds the keys that get furthest along the path without leaving it, hitting something or
 * falling. Braking, corners, ledges, jumps and odd camera angles all follow from that one rule.
 */
final class PathWalker implements Steering {
    private static final double DANGER = 100;
    /** Price of a flight that ends well only when all goes as planned, and the other pushes it is tried with. */
    private static final double RISK = 10;
    private static final double[] SLACK = {0.9, 1.08};
    private static final double ARRIVE = 0.45, EXACT = 0.15, LEFT_END = 0.9;
    private static final double OFF_PATH = 1.5, LOST = 3, MAX_FALL = 3;
    /** Ticks without 0.3 blocks of progress before recovering, and once more before giving up. */
    private static final int PATIENCE = 16, RECOVERY = 8;

    /** Sprinting needs the forward key; sneaking is for the last centimetres and for ledges. */
    private enum Gait { WALK, SPRINT, SNEAK }

    /** Keys as one of eight directions clockwise from forward, or -1 for none. */
    private record Keys(int dir, Gait gait, boolean jump) {
        static final Keys NONE = new Keys(-1, Gait.WALK, false);

        boolean forward() {
            return dir == 0 || dir == 1 || dir == 7;
        }

        Controls controls(float wantYaw) {
            return new Controls(forward(), dir >= 3 && dir <= 5, dir >= 5, dir >= 1 && dir <= 3, jump,
                    gait == Gait.SPRINT, gait == Gait.SNEAK, wantYaw);
        }
    }

    private final Body body = new Body();
    private final Set<Pos> trouble = new HashSet<>();
    private Route route;
    private Status status = Status.IDLE;

    // this tick
    private Terrain terrain;
    private PlayerState player;
    private List<Point> obstacles;
    private boolean cameraFree, inWeb;
    private double window, end, floorLimit, webPrice;

    // memory
    private double along;
    private boolean fresh;
    /** New paths in a row that were blocked from the first tick, and whether to walk this one all the same. */
    private int refused;
    private boolean trusted;
    /** The game goes on sprinting for as long as forward is held. */
    private boolean sprinting;
    /** Whether the player ran into something last tick, so that it cannot sprint in this one. */
    private boolean bumped;
    private Keys keys = Keys.NONE;
    private int held;
    private Point lastFeet;
    private float lastYaw;
    private double lastGround;
    private float wantYaw = Float.NaN;
    private double saved;
    private boolean fast = true;
    private double reached, stuckAt;
    private int stalled, recoveries, recovering;
    private Point recoverFrom;

    @Override
    public void follow(NavPath path) {
        if (path == null || path.points().isEmpty()) {
            reset();
            return;
        }
        if (route != null && route.path == path && status != Status.STUCK) return;
        if (status != Status.MOVING && status != Status.NEEDS_REPLAN) {
            stalled = recoveries = recovering = 0;
        }
        route = new Route(path);
        fresh = true;
        trusted = false;
        status = Status.MOVING;
    }

    @Override
    public Status status() {
        return status;
    }

    @Override
    public Set<Pos> trouble() {
        return Set.copyOf(trouble);
    }

    @Override
    public void reset() {
        route = null;
        status = Status.IDLE;
        keys = Keys.NONE;
        lastFeet = null;
        wantYaw = Float.NaN;
        saved = 0;
        fast = true;
        refused = held = stalled = recoveries = recovering = 0;
        sprinting = false;
        trouble.clear();
    }

    @Override
    public Controls tick(PlayerState p, NavGrid grid, List<Point> obstacles, boolean cameraFree, double speedLimit) {
        double moved = lastFeet == null || lastFeet.flatDistance(p.feet()) > 3
                ? Math.hypot(p.vx(), p.vz()) : lastFeet.flatDistance(p.feet());
        if (lastFeet == null) lastGround = p.feet().y();
        bumped = p.collided();
        if (bumped && lastFeet != null && keys.dir >= 0) {
            double a = Math.toRadians(lastYaw + 45 * keys.dir);
            bumped = !Body.glancing(-Math.sin(a), Math.cos(a), p.feet().x() - lastFeet.x(), p.feet().z() - lastFeet.z());
        }
        lastFeet = p.feet();
        lastYaw = p.yaw();
        if (Float.isNaN(wantYaw)) wantYaw = p.yaw();
        if (route == null || status == Status.STUCK) return rest();
        this.player = p;
        this.obstacles = obstacles;
        this.cameraFree = cameraFree;
        terrain = new Terrain(grid);
        boolean first = fresh;
        sprinting &= !bumped;
        locate(moved);

        Point last = route.point(route.size() - 1);
        double left = last.flatDistance(p.feet());
        if (status == Status.ARRIVED) {
            if (left < LEFT_END) return rest();
            status = Status.MOVING;
            stalled = 0;
        }
        double broken = trusted ? Double.POSITIVE_INFINITY : route.brokenAt(terrain, along, along + 24);
        if (first && broken < Double.POSITIVE_INFINITY && ++refused > 1) {
            // the planner insists, so asking again would go on for ever; if it really is blocked we notice by not getting on
            trusted = true;
            broken = Double.POSITIVE_INFINITY;
        } else if (first && broken == Double.POSITIVE_INFINITY) {
            refused = 0;
        }
        end = Math.clamp(broken - 0.9, along, route.length);
        boolean level = route.level(along, p.feet().y());
        boolean lost = !p.inFluid() && p.onGround() && (route.off > OFF_PATH || !level);
        // pressed against the inside of a bend, with the path on the other side: a path from right here is better
        boolean cutOff = p.onGround() && stalled > PATIENCE / 2 && route.off > 0.5;
        status = lost || cutOff || broken < Double.POSITIVE_INFINITY ? Status.NEEDS_REPLAN : Status.MOVING;
        if (lost && (route.off > LOST || !level)) return rest();
        if (status == Status.MOVING && arrived(last, left)) {
            status = Status.ARRIVED;
            return rest();
        }

        lead(moved);
        if (p.inFluid()) return swim();
        double ground = p.onGround() ? p.feet().y() : Math.min(p.feet().y(), route.pointAt(along).y());
        double lowestAhead = Math.min(ground, route.lowest(along, Math.min(route.length, along + window)));
        if (p.onGround()) lastGround = p.feet().y();
        // never fall deeper than the path does, nor past several of its drops in one go
        floorLimit = Math.max(lowestAhead - 1.2, lastGround - 0.2 - Math.max(MAX_FALL, route.deepestDrop(along, along + 2)));

        // cobwebs are kept out of unless the path itself leads through one
        body.webs = websNear(p.feet());
        body.set(p, false);
        inWeb = body.webs && body.inWeb(terrain);
        webPrice = !body.webs || inWeb ? 0 : 0.6 * Math.max(0, 1 - stalled / 10.0);
        for (double s = 0; s <= 2.5 && webPrice > 0; s += 0.5) {
            Pos c = cell(route.pointAt(Math.min(route.length, along + s)));
            if (terrain.web(c.x(), c.y(), c.z()) || terrain.web(c.x(), c.y() + 1, c.z())) webPrice = 0;
        }
        Gait allowed = pace(moved, speedLimit);
        if (watch(allowed, speedLimit)) return rest();
        if (recovering > 0) return hold(recover());
        return hold(choose(allowed));
    }

    private Controls rest() {
        keys = Keys.NONE;
        held = 0;
        sprinting = false;
        return Controls.none(wantYaw);
    }

    private Controls hold(Keys next) {
        held = next.dir == keys.dir && next.gait == keys.gait ? held + 1 : 0;
        keys = next;
        sprinting = next.forward() && !bumped && (sprinting || next.gait == Gait.SPRINT);
        return next.controls(wantYaw);
    }

    /** Finds the player on the path. A new path is searched further, since the player walked on while it was planned. */
    private void locate(double moved) {
        Point f = player.feet();
        window = 3 + 6 * moved;
        if (fresh) {
            fresh = false;
            route.project(f.x(), f.y(), f.z(), player.onGround(), 0, 4 + 10 * moved);
            reached = stuckAt = route.along;
        } else {
            route.project(f.x(), f.y(), f.z(), player.onGround(), along, along + window);
        }
        along = route.along;
    }

    private boolean arrived(Point last, double left) {
        if (!player.onGround() || Math.abs(player.feet().y() - last.y()) > 0.7 || route.length - along > 1) return false;
        // a path shorter than a step is there for its exact end
        double near = route.length < 0.8 ? EXACT : ARRIVE;
        if (left > near) return left < LEFT_END - 0.1 && stalled > PATIENCE / 2;
        body.set(player, inWeb);
        coast();
        return Math.hypot(body.x - last.x(), body.z - last.z()) <= near;
    }

    // ---- camera ------------------------------------------------------------------------------

    /** Turns wantYaw towards a point ahead on the path; the point is further away at speed and nearer before corners. */
    private void lead(double moved) {
        double ahead = 2 + 7 * moved;
        while (ahead > 1.2 && !route.nearlyStraight(along, Math.min(route.length, along + ahead))) ahead -= 0.4;
        Point to = route.pointAt(Math.min(route.length, along + ahead)), f = player.feet();
        if (to.flatDistance(f) < 0.8) return;
        float target = (float) Math.toDegrees(Math.atan2(f.x() - to.x(), to.z() - f.z()));
        float turn = wrap(target - wantYaw);
        if (Math.abs(turn) < 1) return;
        wantYaw = wrap(wantYaw + Math.clamp(turn * 0.4f, -25f, 25f));
    }

    private static float wrap(float a) {
        a %= 360;
        return a >= 180 ? a - 360 : a < -180 ? a + 360 : a;
    }

    // ---- speed -------------------------------------------------------------------------------

    /**
     * The fastest gait allowed now, or null to let go of the keys. Walked distance is compared with the wanted average,
     * and the gait only changes after getting a few ticks ahead or behind, so it looks like easing off and not flicker.
     */
    private Gait pace(double moved, double limit) {
        double top = Body.topSpeed(player.walkSpeed(), true);
        if (limit >= 0.97) {
            saved = 0;
            fast = true;
            return Gait.SPRINT;
        }
        if (limit <= 0) return null;
        double slack = 2 * top;
        saved = Math.clamp(saved + limit * top - moved, -1.5 * slack, 1.5 * slack);
        if (saved > slack) fast = true;
        else if (saved < -slack) fast = false;
        if (limit > 0.75) return fast ? Gait.SPRINT : Gait.WALK;
        return fast ? Gait.WALK : null;
    }

    // ---- choosing keys -------------------------------------------------------------------------

    private Keys choose(Gait allowed) {
        if (player.onGround()) {
            Keys jump = jump(allowed);
            if (jump != null) return jump;
        }
        double top = Body.topSpeed(player.walkSpeed(), true), left = end - along;
        int ticks = left < 2 * top + 0.3 ? 1 : Math.clamp(Math.round(1.3 / top), 2, 5);
        best = Keys.NONE;
        bestValue = value(best, ticks);
        // told to wait or to stop sprinting, or the way on is blocked right here and a new path is coming: roll to a stop
        boolean wait = allowed == null || allowed == Gait.WALK && sprinting || status == Status.NEEDS_REPLAN && left < 0.3;
        if (wait && bestValue > -DANGER / 2) return best;
        double none = bestValue;
        weigh(Gait.WALK, ticks);
        if (allowed == Gait.SPRINT) weigh(Gait.SPRINT, ticks);
        if (left < 1.5 && player.walkSpeed() > 0.15 || best.dir < 0 || bestValue < none + 0.1) {
            // nothing gets on at full stride, or the end is near: also try a tap and tiptoeing
            if (ticks > 1) weigh(Gait.WALK, 1);
            if (player.onGround()) weigh(Gait.SNEAK, Math.max(ticks, 2));
        }
        // when nothing is safe, sneaking at least keeps the feet on the block
        return bestValue < -DANGER / 2 && player.onGround() ? new Keys(best.dir, Gait.SNEAK, false) : best;
    }

    private Keys best;
    private double bestValue;
    /** Share of the real push used in {@link #run}, and whether that run left the ground. */
    private double push = 1;
    private boolean flew;

    /** Tries all directions with one gait and remembers the best. */
    private void weigh(Gait gait, int ticks) {
        for (int dir = 0; dir < 8; dir++) {
            Keys k = new Keys(dir, gait, false);
            if (gait == Gait.SPRINT && !k.forward()) continue;
            double v = value(k, ticks);
            if (v > bestValue) {
                bestValue = v;
                best = k;
            }
        }
    }

    /** Keys to jump with this tick, or null when no jump is due or none would land well. */
    private Keys jump(Gait allowed) {
        int i = route.nextJump(along, player.feet().y());
        if (i < 0 || route.at[i] > end + 1e-6) return null;
        double speed = Math.hypot(player.vx(), player.vz()) + Body.groundPush(player.walkSpeed(), true);
        boolean gap = route.move(i) == Move.GAP;
        // reaching the height of a block takes three ticks, so running jumps start that far from its face
        if (gap ? along < route.at[i - 1] + 0.1 : route.at[i] - 0.8 - along > 4 * speed + 0.2) return null;
        Keys best = null;
        double bestValue = -1;
        for (int dir = 0; dir < 8; dir++) {
            for (Gait gait : Gait.values()) {
                Keys k = new Keys(dir, gait, true);
                if (gait == Gait.SNEAK || gait == Gait.SPRINT && (!k.forward() || allowed != Gait.SPRINT && !gap)) continue;
                double v = value(k, 1);
                if (v > bestValue && landedAt >= route.point(i).y() - 0.15 && landedAlong > route.at[i] - 0.8) {
                    bestValue = v;
                    best = k;
                }
            }
        }
        return best;
    }

    /** Where the last {@link #value} run first touched the ground after a jump. */
    private double landedAt, landedAlong;

    /** How good it is to hold these keys for some ticks (or until landing) and then let go. */
    private double value(Keys k, int ticks) {
        double v = player.onGround() && stalled < PATIENCE / 2 && risky(k, ticks) ? -RISK : 0;
        v += run(k, ticks);
        route.project(body.x, body.y, body.z, body.ground, along, Math.min(end, along + window));
        double heldAlong = route.along, heldOff = route.off;
        landedAt = body.ground ? body.y : Double.NEGATIVE_INFINITY;
        landedAlong = heldAlong;
        v += coast();
        route.project(body.x, body.y, body.z, body.ground, along, Math.min(end, along + window));
        double restAlong = route.along, restOff = route.off;
        // getting on matters more the longer we stand still, so that no small dislike can hold us up
        double urge = 1 + Math.max(0, stalled - 3) * 0.3;
        v += urge * (0.7 * (heldAlong - along) + 0.3 * (restAlong - along)) - astray(heldOff);
        boolean atEnd = restAlong > end - 0.05;
        v -= atEnd ? 3 * restOff * restOff : (player.onGround() && !k.jump ? 0.3 : 0.8) * astray(restOff);
        // resting beside the path a level too low is hard to mend, a level too high only a detour
        if (body.ground && body.y < Math.min(player.feet().y(), route.lowest(restAlong - 1, restAlong + 1)) - 0.3) v -= 3;
        if (body.ground && body.y > route.highest(restAlong - 1, restAlong + 1) + 0.3) v -= 0.5;
        if (onRim()) v -= 0.6;
        // hanging on the rim above the end is not there yet
        if (atEnd && body.ground && body.y > route.pointAt(route.length).y() + 0.7 && end == route.length) v -= 0.5;
        if (k.dir != keys.dir || k.gait != keys.gait) v -= held < 3 || !player.onGround() ? 0.14 : 0.06;
        if (cameraFree && k.dir != 0) v -= k.dir >= 3 && k.dir <= 5 ? 0.15 : 0.06;
        return v;
    }

    /** Price of being this far beside the path: little within the width of a cell, steep beyond. */
    private static double astray(double off) {
        return off * off + 3 * Math.max(0, off - 0.8);
    }

    /** Whether these keys lead off the ground and a slightly shorter or longer flight would end in harm. */
    private boolean risky(Keys k, int ticks) {
        boolean harm = false;
        for (int i = 0; i < SLACK.length && !harm; i++) {
            push = SLACK[i];
            double v = run(k, ticks);
            harm = flew && (onRim() || v + coast() <= -DANGER);
            if (!flew) break;
        }
        push = 1;
        return harm;
    }

    /** Runs the body with keys held; returns the (negative) value of what it met on the way. */
    private double run(Keys k, int ticks) {
        body.set(player, inWeb);
        body.vx *= push;
        body.vz *= push;
        flew = false;
        double ix = 0, iz = 0;
        double[] boost = null;
        boolean sprint = k.forward() && !bumped && (sprinting || k.gait == Gait.SPRINT), sneak = k.gait == Gait.SNEAK;
        if (k.dir >= 0) {
            double a = Math.toRadians(player.yaw() + 45 * k.dir);
            ix = -Math.sin(a);
            iz = Math.cos(a);
        }
        if (k.jump && sprint) {
            double a = Math.toRadians(player.yaw());
            boost = new double[]{-push * Math.sin(a), push * Math.cos(a)};
        }
        double v = 0;
        for (int t = 0; t < ticks || t < 16 && !body.ground; t++) {
            // sneaking slows down one tick after the key
            double size = push * Body.input(k.dir % 2 != 0, (t == 0 ? keys.gait : k.gait) == Gait.SNEAK);
            body.step(terrain, ix * size, iz * size, sprint, sneak, k.jump && t == 0, boost, player.walkSpeed());
            double met = met();
            v += met;
            if (met <= -DANGER) break;
            flew |= !body.ground;
            sprint = k.forward() && !body.bumped && (sprint || k.gait == Gait.SPRINT);
        }
        return v;
    }

    /** Lets the body roll and fall until it rests. */
    private double coast() {
        double v = 0;
        for (int t = 0; t < 24 && !(body.ground && Math.hypot(body.vx, body.vz) < 0.02); t++) {
            body.step(terrain, 0, 0, false, false, false, null, player.walkSpeed());
            double met = met();
            v += met;
            if (met <= -DANGER) break;
        }
        return v;
    }

    /** Whether the body stands on the very edge of a block with its middle over something deadly. */
    private boolean onRim() {
        return body.ground && !body.supported(terrain, 0.12)
                && Double.isInfinite(terrain.fall(Terrain.floor(body.x), Terrain.floor(body.z), body.y, 3));
    }

    private double met() {
        if (body.y < floorLimit || body.harmed(terrain)) return -DANGER;
        double v = webPrice > 0 && body.inWeb(terrain) ? -webPrice : 0;
        for (Point o : obstacles) {
            if (Math.abs(o.x() - body.x) < 0.65 && Math.abs(o.z() - body.z) < 0.65 && Math.abs(o.y() - body.y) < 1.8) v -= 0.35;
        }
        return v;
    }

    /** Looks for cobwebs around the player; most of the time there are none and the body is run faster. */
    private boolean websNear(Point f) {
        int x = Terrain.floor(f.x()), y = Terrain.floor(f.y()), z = Terrain.floor(f.z());
        for (int cx = x - 3; cx <= x + 3; cx++)
            for (int cz = z - 3; cz <= z + 3; cz++)
                for (int cy = y - 2; cy <= y + 3; cy++) if (terrain.web(cx, cy, cz)) return true;
        return false;
    }

    private Controls swim() {
        Point to = route.pointAt(Math.min(route.length, along + 1.5)), f = player.feet();
        double yaw = Math.toDegrees(Math.atan2(f.x() - to.x(), to.z() - f.z()));
        int dir = Math.floorMod(Math.round((yaw - player.yaw()) / 45), 8);
        return hold(new Keys(dir, Gait.WALK, true));
    }

    // ---- getting stuck ---------------------------------------------------------------------------

    /** Counts ticks without progress; starts a recovery and then gives up. Returns true when stuck for good. */
    private boolean watch(Gait allowed, double limit) {
        if (along > reached + 0.3) {
            reached = along;
            if (reached > stuckAt + 1.5) recoveries = 0;
            stalled = 0;
        }
        if (allowed == null || recovering > 0) return false;
        Point f = player.feet();
        int patience = inWeb ? PATIENCE * 3
                : terrain.grid.slow(Terrain.floor(f.x()), Terrain.floor(f.y() - 0.1), Terrain.floor(f.z())) ? PATIENCE * 2 : PATIENCE;
        if (++stalled <= patience / Math.clamp(limit, 0.5, 1)) return false;
        if (player.onGround() && f.y() < route.lowest(along - 1, along + 1) - Terrain.STEP) {
            // slipped off beside the path: no jump of it leads back up
            status = Status.NEEDS_REPLAN;
            return true;
        }
        stalled = 0;
        if (recoveries++ == 0) {
            recovering = RECOVERY;
            stuckAt = reached;
            recoverFrom = player.feet();
            return false;
        }
        trouble.clear();
        for (double s = 0.5; s <= 1.5; s += 0.5) trouble.add(cell(route.pointAt(Math.min(route.length, along + s))));
        trouble.remove(cell(player.feet()));
        status = Status.STUCK;
        return true;
    }

    /** The foot cell of a standing height: a floor up to 0.35 lower than a full block still counts as that block. */
    private static Pos cell(Point p) {
        return new Point(p.x(), p.y() + 0.35, p.z()).block();
    }

    /** Steps aside and back to where there is room, with a hop at the start. */
    private Keys recover() {
        recovering--;
        Point f = player.feet();
        if (recoverFrom.flatDistance(f) > 0.9) recovering = 0;
        if (recovering < RECOVERY - 1 && keys.dir >= 0) {
            Keys same = new Keys(keys.dir, Gait.WALK, false);
            if (run(same, 2) + coast() > -DANGER / 2) return same;
        }
        Point to = route.pointAt(Math.min(route.length, along + 1));
        double dx = to.x() - f.x(), dz = to.z() - f.z(), len = Math.max(1e-6, Math.hypot(dx, dz));
        Keys best = Keys.NONE;
        double bestRoom = 0.1;
        for (int dir = 0; dir < 8; dir++) {
            Keys k = new Keys(dir, Gait.WALK, false);
            double v = run(k, 4) + coast();
            double mx = body.x - f.x(), mz = body.z - f.z();
            double back = -(mx * dx + mz * dz) / len, side = Math.abs(mx * dz - mz * dx) / len;
            double room = v + Math.min(side, 1) + 0.5 * Math.clamp(back, -1, 1);
            if (room > bestRoom) {
                bestRoom = room;
                best = k;
            }
        }
        Keys hop = new Keys(best.dir, Gait.WALK, true);
        return player.onGround() && run(hop, 1) + coast() > -DANGER / 2 ? hop : best;
    }
}
