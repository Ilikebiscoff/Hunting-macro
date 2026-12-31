package com.nablzz.addons.flint.path.sim;

import com.nablzz.addons.flint.path.Controls;
import com.nablzz.addons.flint.path.NavPath;
import com.nablzz.addons.flint.path.PlanRequest;
import com.nablzz.addons.flint.path.PlanResult;
import com.nablzz.addons.flint.path.PlayerState;
import com.nablzz.addons.flint.path.Point;
import com.nablzz.addons.flint.path.Pos;
import com.nablzz.addons.flint.path.Stand;
import com.nablzz.addons.flint.path.Steering;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Plays the mod's loop: take a snapshot, plan (the answer comes 1 to 3 ticks later), follow, tick, mine, and plan again
 * when the steering asks for it or arrived. Everything random comes from the seed.
 */
public final class SimRun {
    /** How long the player may take 60 ticks to move less than this. */
    static final int STUCK_TICKS = 60;
    static final double STUCK_BLOCKS = 0.5;
    /** Movement key changes per second of walking, on average, at walk speed 0.1. Faster players meet corners faster. */
    static final double KEYS_FREE = 6, KEYS_BUSY = 9, KEYS_PER_SPEED = 8;
    /** Largest change of wantYaw in one tick while the same path is followed, and how often it may be broken. */
    static final float YAW_JUMP = 75;

    /** Something that walks to and fro between two points. */
    public record Walker(Point a, Point b, double speed) {
        Point at(int tick) {
            double l = a.distance(b), d = l == 0 ? 0 : tick * speed % (2 * l);
            double t = l == 0 ? 0 : (d > l ? 2 * l - d : d) / l;
            return new Point(a.x() + (b.x() - a.x()) * t, a.y() + (b.y() - a.y()) * t, a.z() + (b.z() - a.z()) * t);
        }
    }

    public record Event(int tick, Consumer<SimWorld> change) {}

    /** What to run. Fields have the usual values; tests change what they need. */
    public static final class Setup {
        SimWorld world;
        Point start, goal;
        /** Mine gravel stand after stand, instead of only walking to the goal. */
        boolean mine;
        boolean busyCamera;
        double walkSpeed = 0.1;
        double speedLimit = 1;
        long seed;
        int maxTicks = 1200, stands = 4, minePace = 6;
        /** Sideways size of the snapshot around the player, 0 for the whole world. */
        int radius;
        /** Plan again every so many ticks although nothing changed, 0 for never. */
        int replanEvery;
        /** Compare every plan with the oracle, not only check what it returned. */
        boolean oracle = true;
        /** The way is easy, so not arriving is a fault even when the planner says there is no way. */
        boolean mustArrive;
        /** Write down every tick in {@link SimRun#traced}. */
        boolean trace;
        PlanRequest.Options options = PlanRequest.Options.DEFAULT;
        List<Walker> walkers = List.of();
        List<Event> events = List.of();

        Setup(SimWorld world) {
            this.world = world;
            start = world.start;
            goal = world.goal;
        }

        Setup with(double walkSpeed, boolean busy) {
            this.walkSpeed = walkSpeed;
            busyCamera = busy;
            return this;
        }
    }

    public final List<Fault.Found> faults = new ArrayList<>();
    public final List<Point> track = new ArrayList<>();
    public final List<Long> planNanos = new ArrayList<>();
    public boolean arrived;
    public int ticks, walkTicks, keyChanges, plans, replans, mined, standsDone, blindTargets, standTargets;
    public double distance, planned;
    public float worstYawJump;
    public final StringBuilder traced = new StringBuilder();

    private final SimNav nav;
    private Setup set;
    private SimWorld world;
    private final Random random;
    private final SimPlayer player;
    private final Camera camera;
    private Steering steering;

    private NavPath path;
    private Track along;
    private double furthest;
    private int followed;
    private Stand stand;
    private PlanResult waiting;
    private int deliverAt = -1;
    private boolean complete;
    private int dry, blind;
    private double pace;

    private SimRun(SimNav nav, Setup set) {
        this.nav = nav;
        this.set = set;
        world = set.world.copy();
        random = new Random(set.seed * 31 + 7);
        float yaw = random.nextInt(360) - 180;
        player = new SimPlayer(set.start, yaw);
        player.walkSpeed = set.walkSpeed;
        player.onGround = PathCheck.support(world, set.start.x(), set.start.y(), set.start.z(), 0.01);
        camera = new Camera(yaw);
        steering = nav.steering().get();
    }

    public static SimRun run(SimNav nav, Setup set) {
        SimRun r = new SimRun(nav, set);
        try {
            r.loop();
            r.finish();
        } catch (RuntimeException | StackOverflowError e) {
            StackTraceElement[] t = e.getStackTrace();
            r.fault(Fault.EXCEPTION, e + (t.length > 0 ? " at " + t[0] : ""));
        }
        return r;
    }

    /** Drops the world and the track, so thousands of finished runs fit in memory. No picture after this. */
    void release() {
        pace = pace();
        world = null;
        set = null;
        steering = null;
        path = null;
        stand = null;
        waiting = null;
        track.clear();
    }

    public boolean ok() {
        return faults.isEmpty();
    }

    public boolean has(Fault f) {
        return faults.stream().anyMatch(x -> x.fault() == f);
    }

    /** Average speed while walking, 1 is plain walking without stops. Sprinting gives up to 1.3. */
    public double pace() {
        if (set == null) return pace;
        return walkTicks == 0 ? 0 : distance / walkTicks / (set.walkSpeed * 2.1586);
    }

    /** Not counting a few presses for setting off and stopping on each path. */
    public double keysPerSecond() {
        return walkTicks == 0 ? 0 : Math.max(0, keyChanges - 4 * plans) * 20.0 / walkTicks;
    }

    private void fault(Fault f, String text) {
        if (!has(f)) faults.add(new Fault.Found(f, ticks, text));
    }

    private boolean waitingForPlan() {
        return deliverAt >= 0;
    }

    private void request() {
        if (waitingForPlan()) return;
        SimBlocks g = set.radius > 0 ? world.snapshot(player.feet().block(), set.radius, set.radius) : world.snapshot();
        List<Pos> gravel = new ArrayList<>();
        if (set.mine) for (Pos p : world.gravel()) if (g.inside(p.x(), p.y(), p.z()) && exposed(g, p)) gravel.add(p);
        List<Point> others = new ArrayList<>();
        for (Walker w : set.walkers) others.add(w.at(ticks));
        Set<Pos> keep = stand == null ? Set.of() : Set.copyOf(stand.targets());
        PlanRequest q = new PlanRequest(g, player.feet(), List.copyOf(gravel), set.goal, keep, Set.copyOf(steering.trouble()), others, set.options);
        List<Fault.Found> found = new ArrayList<>();
        long t = System.nanoTime();
        waiting = PlanCheck.plan(nav, q, found);
        planNanos.add(System.nanoTime() - t);
        plans++;
        if (waiting != null) {
            // While the player is in the air or in a block that just fell, only what was returned is judged.
            found.addAll(PlanCheck.check(q, waiting, set.oracle && player.onGround));
            if (waiting.stands().isEmpty() && waiting.toGoal() == null && set.mustArrive)
                found.add(new Fault.Found(Fault.NOT_THERE, -1, "the planner found nothing to do from " + PathCheck.show(player.feet())));
        }
        for (Fault.Found f : found) fault(f.fault(), f.text());
        deliverAt = ticks + 1 + random.nextInt(3);
    }

    static boolean exposed(SimBlocks g, Pos p) {
        return g.type(p.x() + 1, p.y(), p.z()) == 1 || g.type(p.x() - 1, p.y(), p.z()) == 1 || g.type(p.x(), p.y() + 1, p.z()) == 1
                || g.type(p.x(), p.y() - 1, p.z()) == 1 || g.type(p.x(), p.y(), p.z() + 1) == 1 || g.type(p.x(), p.y(), p.z() - 1) == 1;
    }

    private void loop() {
        boolean mining = false, inFluid = true, grounded = false, wasOnGround = player.onGround;
        double lastGroundY = player.y;
        SimBlocks groundView = world.snapshot();
        Point groundAt = player.feet(), anchor = player.feet();
        int anchorTick = 0, burst = 0, burstTick = 0, yawJumps = 0;
        Controls last = null;
        float lastWant = 0;
        boolean lastFree = true;
        Pos aim = null;
        int aimTicks = 0;
        float idleYaw = camera.yaw;
        double budget = 100;
        List<Float> headings = new ArrayList<>();
        request();
        for (ticks = 0; ticks < set.maxTicks; ticks++) {
            world.tick();
            for (Event e : set.events) if (e.tick == ticks) e.change.accept(world);
            SimBlocks g = set.radius > 0 ? world.snapshot(player.feet().block(), set.radius, set.radius) : world.snapshot();
            List<Point> others = new ArrayList<>();
            for (Walker w : set.walkers) others.add(w.at(ticks));

            if (waitingForPlan() && ticks >= deliverAt) {
                deliverAt = -1;
                PlanResult r = waiting;
                if (r == null) return;
                NavPath next = r.stands().isEmpty() ? r.toGoal() : r.stands().get(0).path();
                stand = r.stands().isEmpty() ? null : r.stands().get(0);
                complete = r.complete();
                if (next == null || next.points().isEmpty()) {
                    // Gravel may still be falling, or the player: look again a few times before giving up.
                    if (world.settled() && player.onGround && ++dry > 3) return;
                    if (path != null) steering.reset();
                    path = null;
                    request();
                    continue;
                }
                dry = 0;
                path = next;
                steering.follow(next);
                along = new Track(next, player.feet());
                furthest = along.s;
                followed = ticks;
                planned += PathCheck.length(next.points());
                budget = ticks + 100 + 4 * PathCheck.length(next.points()) / (set.walkSpeed * 2.1586);
                mining = false;
            }

            // Mining: from a stand all its targets, and with a busy camera also what comes by on the way.
            boolean walking = path != null && !mining;
            if (aim != null && (world.kind(aim) != Kind.GRAVEL || !Oracle.visible(world, player.eye(), aim, 4.5, 5))) aim = null;
            if (aim == null && mining) {
                for (Pos t : stand.targets())
                    if (world.kind(t) == Kind.GRAVEL && Oracle.visible(world, player.eye(), t, 4.5, 7)) {
                        aim = t;
                        aimTicks = 0;
                        break;
                    }
                if (aim == null) {
                    mining = false;
                    path = null;
                    standsDone++;
                    if (standsDone >= set.stands) {
                        arrived = true;
                        return;
                    }
                    replans++;
                    request();
                }
            } else if (aim == null && walking && set.busyCamera && set.mine && ticks % 5 == 0) {
                for (Pos t : near(world, player.feet().block()))
                    if (Oracle.visible(world, player.eye(), t, 4.2, 3)) {
                        aim = t;
                        aimTicks = 0;
                        break;
                    }
            }
            boolean busy = aim != null || set.busyCamera && !set.mine && walking;
            if (busy && aim == null && ticks % 40 == 0) idleYaw = Camera.wrap(idleYaw + random.nextInt(241) - 120);

            // Walk.
            PlayerState state = player.state();
            Controls c = path == null ? Controls.none(camera.yaw) : steering.tick(state, g, others, !busy, set.speedLimit);
            if (c == null) throw new IllegalStateException("tick() returned null");
            if (!Float.isFinite(c.wantYaw())) fault(Fault.YAW_JUMP, "wantYaw " + c.wantYaw());
            if (c.sprint() && (!c.forward() || c.back())) fault(Fault.SPRINT_KEY, "sprint without forward");
            Point before = player.feet();
            player.tick(world, c);
            for (Point o : others) push(o);
            Steering.Status now = path == null ? Steering.Status.IDLE : steering.status();

            // Turn.
            if (aim != null) {
                float want = Camera.yaw(aim.x() + 0.5 - player.x, aim.z() + 0.5 - player.z);
                boolean steep = Math.hypot(aim.x() + 0.5 - player.x, aim.z() + 0.5 - player.z) < 0.7;
                if (!steep) camera.turn(want);
                if ((steep || Math.abs(Camera.wrap(want - camera.yaw)) < 12) && ++aimTicks >= set.minePace) {
                    world.set(aim.x(), aim.y(), aim.z(), Kind.AIR);
                    mined++;
                    aim = null;
                }
            } else if (busy) camera.turn(idleYaw);
            else if (path != null) camera.turn(c.wantYaw());
            player.yaw = camera.yaw;

            if (set.trace) traced.append(String.format(java.util.Locale.ROOT, "%4d %s v %.3f %.3f %.3f yaw %.0f want %.0f %s%s%s%s", ticks, PathCheck.show(player.feet()), player.vx, player.vy, player.vz,
                    state.yaw(), c.wantYaw(), keys(c), player.onGround ? "" : " air", player.collided ? " wall" : "", busy ? " busy " : " ")).append(mining ? "mining\n" : now + "\n");

            // Judge.
            Point p = player.feet();
            track.add(p);
            double moved = p.flatDistance(before);
            distance += moved;
            if (player.onGround) {
                if (grounded && player.landed > set.options.maxDrop() + 0.05 && lastGroundY - p.y() > set.options.maxDrop() + 0.05 && !gone(groundView, groundAt))
                    fault(Fault.FELL, "fell " + PathCheck.fmt(lastGroundY - p.y()) + " to " + PathCheck.show(p));
                grounded = true;
                lastGroundY = p.y();
                groundAt = p;
                groundView = world.snapshot();
            }
            Kind hurt = player.hurtBy(world);
            if (hurt != null && !(ticks < 3)) fault(Fault.HURT, "touched " + hurt + " at " + PathCheck.show(p));
            boolean wet = player.water > 0 || player.lava > 0;
            if (wet && !inFluid) fault(Fault.FLUID, "in " + (player.lava > 0 ? "lava" : "water") + " at " + PathCheck.show(p));
            if (!wet) inFluid = false;

            walking = path != null && !mining && now != Steering.Status.ARRIVED;
            if (!walking || p.distance(anchor) >= STUCK_BLOCKS) {
                anchor = p;
                anchorTick = ticks;
            } else if (ticks - anchorTick >= STUCK_TICKS) fault(Fault.STUCK, "at " + PathCheck.show(p) + ", status " + now + ", keys " + keys(c) + ", path to " + PathCheck.show(path.end()));
            if (walking) {
                walkTicks++;
                if (last != null) {
                    int n = RefSteering.changes(c, last);
                    keyChanges += n;
                    burst = ticks - burstTick > 20 ? 0 : burst;
                    if (burst == 0) burstTick = ticks;
                    burst += n;
                    if (burst > 24) fault(Fault.FLICKER, burst + " key changes in one second");
                }
                if (last != null && lastFree && !busy && ticks - followed > 3) {
                    float d = Math.abs(Camera.wrap(c.wantYaw() - lastWant));
                    // Right at a point the direction to it means nothing.
                    if (moved > 0.05) worstYawJump = Math.max(worstYawJump, d);
                    if (d > YAW_JUMP && ++yawJumps > 2 + walkTicks / 100) fault(Fault.YAW_JUMP, "wantYaw jumped by " + Math.round(d) + " degrees, the " + yawJumps + "th jump");
                }
                if (moved > 0.03) headings.add(Camera.yaw(p.x() - before.x(), p.z() - before.z()));
                if (circling(headings)) fault(Fault.CIRCLING, "turned twice around on the spot at " + PathCheck.show(p));
                along.update(p);
                furthest = Math.max(furthest, along.s);
                if (player.onGround && along.off < 1.5 && furthest - along.s > 1.0 + 0.2) fault(Fault.BACKWARDS, "walked back " + PathCheck.fmt(furthest - along.s) + " blocks at " + PathCheck.show(p));
                if (ticks > budget && now == Steering.Status.MOVING) fault(Fault.NOT_THERE, "still on the way to " + PathCheck.show(path.end()) + " at " + PathCheck.show(p));
            }
            last = walking ? c : null;
            lastWant = c.wantYaw();
            lastFree = !busy;
            if (!faults.isEmpty() && (has(Fault.STUCK) || has(Fault.FELL) || has(Fault.HURT) || has(Fault.NOT_THERE) || has(Fault.CIRCLING))) break;

            // Decide.
            if (path == null || waitingForPlan()) continue;
            if (now == Steering.Status.ARRIVED && !mining) {
                if (p.flatDistance(path.end()) > 1 || Math.abs(p.y() - path.end().y()) > 1.05) fault(Fault.NOT_THERE, "says arrived at " + PathCheck.show(p) + " but the path ends at " + PathCheck.show(path.end()));
                if (stand != null) {
                    mining = true;
                    aim = null;
                    int seen = 0, all = 0;
                    for (Pos t : stand.targets()) {
                        if (world.kind(t) != Kind.GRAVEL) continue;
                        all++;
                        if (Oracle.visible(world, player.eye(), t, 4.5, 9)) seen++;
                    }
                    standTargets += all;
                    blindTargets += all - seen;
                    blind = all > 0 && seen == 0 ? blind + 1 : 0;
                    if (blind > 1) fault(Fault.BLIND_ARRIVAL, "for the second time in a row none of the targets (" + all + ") in sight from " + PathCheck.show(p) + ", stand " + stand.feet());
                } else if (complete) {
                    arrived = true;
                    return;
                } else {
                    // As close as the snapshot allowed: look again from here, and stop when that brings nothing new.
                    if (planned > 0 && PathCheck.length(path.points()) < 1.5 && ++dry > 1) return;
                    replans++;
                    request();
                }
            } else if (now == Steering.Status.NEEDS_REPLAN || now == Steering.Status.STUCK) {
                replans++;
                request();
            } else if (set.replanEvery > 0 && walking && ticks % set.replanEvery == 0) request();
            if (mining && now == Steering.Status.NEEDS_REPLAN) mining = false;
        }
    }

    private void finish() {
        if (replans > 10 + ticks / 20) fault(Fault.REPLAN_STORM, replans + " new plans in " + ticks + " ticks");
        if (!arrived && set.mustArrive && faults.isEmpty()) fault(Fault.NOT_THERE, "not at the end after " + ticks + " ticks, at " + PathCheck.show(player.feet()));
        if (walkTicks > 60 && keysPerSecond() > (set.busyCamera ? KEYS_BUSY : KEYS_FREE) + KEYS_PER_SPEED * (set.walkSpeed - 0.1)) fault(Fault.FLICKER, PathCheck.fmt(keysPerSecond()) + " key changes per second");
    }

    /** Two full turns one way within four seconds while staying in place. */
    private boolean circling(List<Float> h) {
        int n = h.size();
        if (n < 20) return false;
        double sum = 0;
        for (int i = n - 1; i > 0 && i > n - 80; i--) {
            float d = Camera.wrap(h.get(i) - h.get(i - 1));
            if (Math.abs(d) < 120) sum += d;
            if (Math.abs(sum) > 720) {
                int ago = Math.min(track.size() - 1, n - i);
                return track.get(track.size() - 1).flatDistance(track.get(track.size() - 1 - ago)) < 3;
            }
        }
        return false;
    }

    /** The blocks the player last stood on are not there any more, so the fall is not the steering's fault. */
    private boolean gone(SimBlocks old, Point p) {
        for (int x = SimBlocks.floor(p.x() - 0.3); x <= SimBlocks.floor(p.x() + 0.3); x++)
            for (int z = SimBlocks.floor(p.z() - 0.3); z <= SimBlocks.floor(p.z() + 0.3); z++) {
                int y = SimBlocks.floor(p.y() - 0.01);
                if (old.kind(x, y, z).top > 0 && world.kind(x, y, z).top == 0) return true;
            }
        return false;
    }

    /** Entity.push between two players that overlap. */
    private void push(Point o) {
        double dx = player.x - o.x(), dz = player.z - o.z(), m = Math.max(Math.abs(dx), Math.abs(dz));
        if (m >= 0.6 || Math.abs(player.y - o.y()) >= 1.8 || m < 0.01) return;
        double r = Math.sqrt(m), k = Math.min(1, 1 / r) * 0.05 / r;
        player.vx += dx * k;
        player.vz += dz * k;
    }

    private static List<Pos> near(SimBlocks g, Pos c) {
        List<Pos> l = new ArrayList<>();
        for (int y = -1; y <= 4; y++) for (int z = -4; z <= 4; z++) for (int x = -4; x <= 4; x++) if (g.gravel(c.x() + x, c.y() + y, c.z() + z)) l.add(c.offset(x, y, z));
        l.sort(java.util.Comparator.comparingDouble(p -> p.center().distance(new Point(c.x() + 0.5, c.y() + 1.6, c.z() + 0.5))));
        return l;
    }

    static String keys(Controls c) {
        return (c.forward() ? "W" : "") + (c.left() ? "A" : "") + (c.back() ? "S" : "") + (c.right() ? "D" : "") + (c.jump() ? " jump" : "") + (c.sprint() ? " sprint" : "") + (c.sneak() ? " sneak" : "");
    }

    /** One line of numbers for the reports. */
    public String numbers() {
        double ms = planNanos.stream().mapToLong(Long::longValue).max().orElse(0) / 1e6;
        return String.format(java.util.Locale.ROOT, "%d ticks, %.1f blocks (planned %.1f), pace %.2f, %d plans, %d replans, %.1f keys/s, %d mined, yaw jump %.0f, slowest plan %.1f ms",
                ticks, distance, planned, pace(), plans, replans, keysPerSecond(), mined, worstYawJump, ms);
    }

    /** Top view at the height of the track: '#' and other blocks in the way, '.' floor, ' ' no floor within 3, '+' planned, '*' walked. */
    public String picture() {
        int[][] level = new int[world.sizeZ][world.sizeX];
        for (int z = 0; z < world.sizeZ; z++)
            for (int x = 0; x < world.sizeX; x++) {
                double bd = 1e9;
                level[z][x] = SimBlocks.floor(set.start.y() + 0.01);
                for (int i = 0; i < track.size(); i += 4) {
                    Point p = track.get(i);
                    double d = Math.hypot(p.x() - world.minX - x - 0.5, p.z() - world.minZ - z - 0.5);
                    if (d < bd - 1e-9) {
                        bd = d;
                        level[z][x] = SimBlocks.floor(p.y() + 0.01);
                    }
                }
            }
        char[][] c = new char[world.sizeZ][world.sizeX];
        for (int z = 0; z < world.sizeZ; z++)
            for (int x = 0; x < world.sizeX; x++) {
                int y = level[z][x], wx = world.minX + x, wz = world.minZ + z;
                Kind at = world.kind(wx, y, wz), head = world.kind(wx, y + 1, wz);
                char s = at != Kind.AIR ? at.symbol : head != Kind.AIR ? head.symbol : ' ';
                for (int d = 1; s == ' ' && d <= 4; d++) {
                    Kind k = world.kind(wx, y - d, wz);
                    if (k != Kind.AIR) s = k.hazard() || k.fluid() ? k.symbol : '.';
                }
                c[z][x] = s;
            }
        if (path != null) for (Point p : path.points()) mark(c, p, '+');
        for (Point p : track) mark(c, p, '*');
        mark(c, set.start, 'S');
        if (set.goal != null) mark(c, set.goal, 'E');
        if (!track.isEmpty()) mark(c, track.get(track.size() - 1), '@');
        StringBuilder b = new StringBuilder("x from " + world.minX + ", z from " + world.minZ + "; S start, E goal, * walked, + planned, @ player at the end\n");
        for (char[] row : c) b.append(new String(row).stripTrailing()).append('\n');
        return b.toString();
    }

    private void mark(char[][] c, Point p, char s) {
        int x = SimBlocks.floor(p.x()) - world.minX, z = SimBlocks.floor(p.z()) - world.minZ;
        if (z >= 0 && x >= 0 && z < c.length && x < c[0].length) c[z][x] = s;
    }
}
