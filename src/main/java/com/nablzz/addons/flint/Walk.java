package com.nablzz.addons.flint;

import com.nablzz.addons.flint.path.Controls;
import com.nablzz.addons.flint.path.Nav;
import com.nablzz.addons.flint.path.NavPath;
import com.nablzz.addons.flint.path.PathPlanner;
import com.nablzz.addons.flint.path.PlanRequest;
import com.nablzz.addons.flint.path.PlanResult;
import com.nablzz.addons.flint.path.PlayerState;
import com.nablzz.addons.flint.path.Point;
import com.nablzz.addons.flint.path.Pos;
import com.nablzz.addons.flint.path.Stand;
import com.nablzz.addons.flint.path.Steering;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** Joins the pathfinder to the game: plans in the background and turns the steering's answer into key presses. */
final class Walk {
    private static final double GRAVEL_RADIUS = 40;
    private static final long AVOID_MS = 30_000;

    private record Answer(int job, boolean forGoal, PlanResult result, long tookMs) {}

    private final PathPlanner planner = Nav.planner();
    private final Steering steering = Nav.steering();
    private final Aim aim;
    private final ExecutorService thread = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "flint-planner");
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });
    private final AtomicBoolean busy = new AtomicBoolean();
    private final AtomicReference<Answer> answer = new AtomicReference<>();
    /** Cells that caused trouble, with the time and how often. */
    private final Map<Pos, Long> avoid = new HashMap<>();

    private int job;
    private Stand stand;
    private NavPath path;
    private Point goal;
    private long lastPlan;
    private boolean urgent, reachable = true, goalComplete;
    private String stats = "no plan yet";
    private long worstMs;
    int plans, stuckCount;

    Walk(Aim aim) {
        this.aim = aim;
    }

    void reset() {
        job++;
        stand = null;
        path = null;
        goal = null;
        urgent = true;
        reachable = true;
        goalComplete = false;
        steering.reset();
        if (!Config.pathMemory) avoid.clear();
    }

    NavPath path() {
        return path;
    }

    Stand stand() {
        return stand;
    }

    /** False when the last plan found no gravel to walk to. */
    boolean gravelReachable() {
        return reachable;
    }

    boolean goalComplete() {
        return goalComplete;
    }

    String stats() {
        return stats + "; " + plans + " plans, slowest " + worstMs + " ms, stuck " + stuckCount + " times, steering " + steering.status();
    }

    /** Walk to the best places to mine. */
    void mine(LocalPlayer p, WorldView.Grid g, List<Point> obstacles, long now) {
        if (goal != null) reset();
        if (stand != null && stand.targets().stream().noneMatch(t -> g.gravel(t.x(), t.y(), t.z()))) {
            stand = null;
            urgent = true;
        }
        long every = stand == null ? 400 : 1500;
        if (urgent || now - lastPlan > every) request(p, g, null, obstacles, now);
    }

    /** Walk to a point, however far away. */
    void go(LocalPlayer p, WorldView.Grid g, Point to, List<Point> obstacles, long now) {
        if (goal == null || goal.distance(to) > 1.5) {
            boolean moved = goal != null;
            if (!moved) reset();
            goal = to;
            goalComplete = false;
            urgent = true;
        }
        if (urgent || now - lastPlan > 1500) request(p, g, to, obstacles, now);
    }

    private void request(LocalPlayer p, WorldView.Grid g, Point to, List<Point> obstacles, long now) {
        if (now - lastPlan < 150 || !busy.compareAndSet(false, true)) return;
        lastPlan = now;
        urgent = false;
        avoid.values().removeIf(t -> now - t > AVOID_MS);
        int id = ++job;
        Point start = new Point(p.getX(), p.getY(), p.getZ());
        Set<Pos> keep = stand == null ? Set.of() : Set.copyOf(stand.targets());
        Set<Pos> away = Set.copyOf(avoid.keySet());
        var options = new PlanRequest.Options(Config.reach, Config.spread, Config.gapJumps, 3, 3);
        thread.execute(() -> {
            try {
                long t = System.nanoTime();
                List<Pos> gravel = to == null ? g.exposedGravel(start.x(), start.z(), GRAVEL_RADIUS) : List.of();
                PlanResult r = planner.plan(new PlanRequest(g, start, gravel, to, keep, away, obstacles, options));
                answer.set(new Answer(id, to != null, r, (System.nanoTime() - t) / 1_000_000));
            } catch (RuntimeException e) {
                Chat.log("planner error: " + e);
            } finally {
                busy.set(false);
            }
        });
    }

    private void take() {
        Answer a = answer.getAndSet(null);
        if (a == null || a.job != job || a.forGoal != (goal != null)) return;
        plans++;
        worstMs = Math.max(worstMs, a.tookMs);
        stats = a.result.stats() + " (" + a.tookMs + " ms)";
        if (a.forGoal) {
            goalComplete = a.result.complete();
            if (a.result.toGoal() != null) follow(a.result.toGoal());
            return;
        }
        reachable = !a.result.stands().isEmpty();
        if (!reachable) {
            stand = null;
            path = null;
            return;
        }
        Stand first = a.result.stands().get(0);
        boolean same = stand != null && stand.feet().equals(first.feet());
        stand = first;
        if (!same || steering.status() != Steering.Status.MOVING && steering.status() != Steering.Status.ARRIVED) follow(first.path());
    }

    private void follow(NavPath p) {
        path = p;
        steering.follow(p);
    }

    /** The feet positions still to be walked, nearest first; empty without a path. */
    List<Vec3> ahead(LocalPlayer p) {
        List<Vec3> out = new ArrayList<>();
        if (path == null) return out;
        List<Point> pts = path.points();
        Vec3 me = p.position();
        int next = pts.size() - 1;
        double best = Double.MAX_VALUE;
        for (int i = 1; i < pts.size(); i++) {
            double d = fromStretch(me, vec(pts.get(i - 1)), vec(pts.get(i)));
            if (d > best) continue; // on a corner both stretches are as close: the later one counts
            best = d;
            next = i;
        }
        for (int i = next; i < pts.size(); i++) out.add(vec(pts.get(i)));
        return out;
    }

    private static double fromStretch(Vec3 me, Vec3 a, Vec3 b) {
        Vec3 ab = b.subtract(a), am = me.subtract(a);
        double len = ab.x * ab.x + ab.y * ab.y + ab.z * ab.z;
        double t = len < 1e-9 ? 1 : Math.clamp((am.x * ab.x + am.y * ab.y + am.z * ab.z) / len, 0.0, 1.0);
        return me.distanceToSqr(a.add(ab.scale(t)));
    }

    static Vec3 vec(Point p) {
        return new Vec3(p.x(), p.y(), p.z());
    }

    /**
     * Presses the walking keys for this tick.
     *
     * @param cameraFree nothing is being mined, so look where we go
     * @param limit      0..1 how fast to walk; 0 = stay here
     */
    Steering.Status tick(Minecraft mc, LocalPlayer p, WorldView.Grid g, List<Point> obstacles, boolean cameraFree, double limit, long now) {
        take();
        if (path == null || limit <= 0) {
            Keys.stopWalking(mc.options);
            return Steering.Status.IDLE;
        }
        var v = p.getDeltaMovement();
        // the attribute already contains the sprint bonus while sprinting
        double speed = p.getAttributeValue(Attributes.MOVEMENT_SPEED) / (p.isSprinting() ? 1.3 : 1);
        Controls c = steering.tick(new PlayerState(new Point(p.getX(), p.getY(), p.getZ()), v.x, v.y, v.z, p.getYRot(), p.onGround(),
                p.horizontalCollision, p.isInWater() || p.isInLava(), speed), g, obstacles, cameraFree, limit);
        Keys.hold(mc.options.keyUp, c.forward());
        Keys.hold(mc.options.keyDown, c.back());
        Keys.hold(mc.options.keyLeft, c.left());
        Keys.hold(mc.options.keyRight, c.right());
        Keys.hold(mc.options.keyJump, c.jump());
        Keys.hold(mc.options.keySprint, c.sprint());
        Keys.hold(mc.options.keyShift, c.sneak());
        if (cameraFree) aim.lookAlong(c.wantYaw(), 9);

        Steering.Status s = steering.status();
        if (s == Steering.Status.STUCK || s == Steering.Status.NEEDS_REPLAN) {
            if (s == Steering.Status.STUCK) {
                stuckCount++;
                for (Pos t : steering.trouble()) avoid.put(t, now);
            }
            urgent = true;
        }
        return s;
    }

    /** Players and mobs close by. */
    static List<Point> obstacles(Minecraft mc, LocalPlayer p) {
        List<Point> out = new ArrayList<>();
        for (var e : mc.level.entitiesForRendering())
            if (e != p && e instanceof LivingEntity && !(e instanceof ArmorStand) && e.distanceTo(p) < 12)
                out.add(new Point(e.getX(), e.getY(), e.getZ()));
        return out;
    }
}
