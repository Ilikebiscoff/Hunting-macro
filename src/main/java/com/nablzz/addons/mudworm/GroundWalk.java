package com.nablzz.addons.mudworm;

import com.nablzz.addons.flint.path.Controls;
import com.nablzz.addons.flint.path.Move;
import com.nablzz.addons.flint.path.Nav;
import com.nablzz.addons.flint.path.NavPath;
import com.nablzz.addons.flint.path.PathPlanner;
import com.nablzz.addons.flint.path.PlanRequest;
import com.nablzz.addons.flint.path.PlanResult;
import com.nablzz.addons.flint.path.PlayerState;
import com.nablzz.addons.flint.path.Point;
import com.nablzz.addons.flint.path.Pos;
import com.nablzz.addons.flint.path.Steering;
import com.nablzz.addons.movement.Mover;
import com.nablzz.addons.movement.Movement;
import com.nablzz.addons.mudworm.path.Cell;
import com.nablzz.addons.mudworm.path.Cells;
import com.nablzz.addons.mudworm.path.WorldCache;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

/**
 * Walks to a spot over the ground with the Flint path finder and steering, planned on the macro's planner thread. With
 * Instant Transmission or the mix, the {@link Mover} teleports along the same path.
 */
final class GroundWalk {
    enum State { GOING, FAILED }

    /** Time to get there: a fixed part plus some per block of distance, so a spot out of reach on foot is given up. */
    private static final long LIMIT_MS = 15_000, LIMIT_PER_BLOCK_MS = 500, STILL_MS = 8000;
    private static final long PLAN_GAP_MS = 400, REFRESH_MS = 1500;
    private static final int MAX_MISSES = 4, MAX_STUCK = 3, MAX_ARRIVALS = 8;
    /** Path points searched for the player's place on the path while walking, and how far off it may be after a teleport. */
    private static final int WINDOW = 12;
    private static final double OFF_PATH = 2.5;

    private record Answer(int job, PlanResult result, String error) {}

    private final WorldCache cache;
    private final Executor exec;
    private final PathPlanner planner = Nav.planner();
    private final Steering steering = Nav.steering();
    private final Mover mover = new Mover("mudworm");
    private final AtomicBoolean planning = new AtomicBoolean();
    private final AtomicReference<Answer> answer = new AtomicReference<>();
    private final Set<Pos> avoid = new HashSet<>();

    private int job;
    private Point goal;
    private NavPath path;
    private boolean complete, urgent, busy;
    /** The path in steps of a block at most, the place on it, and for each step the next real path point. */
    private List<Vec3> dense = List.of();
    private int[] nextPoint = new int[0];
    private int at;
    private long lastPlan, giveUpAt, stillSince;
    private Vec3 still;
    private int misses, stuck, arrivals;
    private String why = "", stats = "no plan yet";

    GroundWalk(WorldCache cache, Executor exec) {
        this.cache = cache;
        this.exec = exec;
    }

    /** The Mover has the camera, the hotbar and the keys right now. */
    boolean busy() {
        return busy;
    }

    /** What is left of the path, for the overlay. */
    List<Vec3> ahead() {
        return dense.isEmpty() ? List.of() : dense.subList(Math.min(at + 1, dense.size() - 1), dense.size());
    }

    String why() {
        return why;
    }

    String stats() {
        return stats;
    }

    String status() {
        if (busy) return mover.status().isBlank() ? "Teleporting to spot" : mover.status();
        return path == null ? "Planning the way on foot" : "Walking to spot";
    }

    /** The macro was started: forget failed teleports of the last run. */
    void newRun() {
        mover.reset();
    }

    void start(LocalPlayer p, BlockPos spot, long now) {
        clear();
        avoid.clear();
        goal = new Point(spot.getX() + 0.5, spot.getY() + 1, spot.getZ() + 0.5);
        misses = stuck = arrivals = 0;
        why = "";
        lastPlan = 0;
        still = p.position();
        stillSince = now;
        giveUpAt = now + LIMIT_MS + (long) (LIMIT_PER_BLOCK_MS * p.position().distanceTo(new Vec3(goal.x(), goal.y(), goal.z())));
    }

    /** Ends the walk; the keys are the macro's to release. */
    void stop(Minecraft mc) {
        if (goal == null) return;
        clear();
        goal = null;
        busy = false;
        mover.cancel(mc);
    }

    private void clear() {
        job++;
        dropPath();
        steering.reset();
    }

    private void dropPath() {
        path = null;
        dense = List.of();
        at = 0;
        urgent = true;
        complete = false;
    }

    State tick(Minecraft mc, LocalPlayer p, HumanAim aim, long now) {
        Vec3 pos = p.position();
        if (pos.distanceTo(still) > 1.5) {
            still = pos;
            stillSince = now;
        }
        if (now > giveUpAt) return fail("it takes too long");
        if (now - stillSince > STILL_MS) return fail("not getting on");
        if (!busy) take();
        if (misses >= MAX_MISSES) return fail("no way on foot");

        boolean teleports = Movement.mode("mudworm").instant();
        if (busy && !teleports) {
            mover.cancel(mc);
            endBusy(p, aim);
        }
        if (teleports && path != null) {
            if (!busy) place(pos, WINDOW);
            Cells cells = cache.reader();
            Mover.Result r = mover.tick(mc, p, ahead(), b -> landing(cells, b));
            if (r == Mover.Result.BUSY) {
                busy = true;
                return State.GOING;
            }
            if (busy) endBusy(p, aim);
            if (r == Mover.Result.MOVED) {
                release(mc);
                rejoin(p.position());
                return State.GOING;
            }
        }

        if (urgent && now - lastPlan > (misses == 0 ? 150 : PLAN_GAP_MS) || !complete && now - lastPlan > REFRESH_MS) request(p, now);
        if (path == null) {
            release(mc);
            return State.GOING;
        }
        place(pos, WINDOW);
        Vec3 v = p.getDeltaMovement();
        // the attribute already contains the sprint bonus while sprinting
        double speed = p.getAttributeValue(Attributes.MOVEMENT_SPEED) / (p.isSprinting() ? 1.3 : 1);
        Controls c = steering.tick(new PlayerState(new Point(p.getX(), p.getY(), p.getZ()), v.x, v.y, v.z, p.getYRot(),
                p.onGround(), p.horizontalCollision, p.isInWater() || p.isInLava(), speed), cache.ground(), List.of(), true, 1);
        mc.options.keyUp.setDown(c.forward());
        mc.options.keyDown.setDown(c.back());
        mc.options.keyLeft.setDown(c.left());
        mc.options.keyRight.setDown(c.right());
        mc.options.keyJump.setDown(c.jump());
        mc.options.keySprint.setDown(c.sprint());
        mc.options.keyShift.setDown(c.sneak());
        aim.setTarget(c.wantYaw(), 8.0f, 400.0f, 0.8f);

        switch (steering.status()) {
            case STUCK -> {
                avoid.addAll(steering.trouble());
                if (++stuck > MAX_STUCK) return fail("stuck on the way");
                dropPath();
            }
            case NEEDS_REPLAN -> urgent = true;
            case ARRIVED -> {
                // the end of a partial path: go on from here, or learn that this is as close as it gets
                if (++arrivals > MAX_ARRIVALS) return fail("cannot get close enough");
                dropPath();
            }
            default -> {
            }
        }
        return State.GOING;
    }

    private State fail(String reason) {
        why = reason;
        return State.FAILED;
    }

    private void endBusy(LocalPlayer p, HumanAim aim) {
        busy = false;
        aim.reset();
        aim.setTarget(p.getYRot(), p.getXRot(), 400.0f, 0.8f);
    }

    private void request(LocalPlayer p, long now) {
        if (!planning.compareAndSet(false, true)) return;
        lastPlan = now;
        urgent = false;
        int id = job;
        PlanRequest q = new PlanRequest(cache.ground(), new Point(p.getX(), p.getY(), p.getZ()), List.of(), goal, Set.of(),
                Set.copyOf(avoid), List.of(), PlanRequest.Options.DEFAULT);
        exec.execute(() -> {
            try {
                answer.set(new Answer(id, planner.plan(q), null));
            } catch (RuntimeException e) {
                answer.set(new Answer(id, null, String.valueOf(e)));
            } finally {
                planning.set(false);
            }
        });
    }

    private void take() {
        Answer a = answer.getAndSet(null);
        if (a == null || a.job != job) return;
        stats = a.result == null ? "error " + a.error : a.result.stats();
        if (path == null) Chat.log("Ground plan: " + stats);
        if (a.result == null || a.result.toGoal() == null) {
            if (path == null) {
                misses++;
                urgent = true;
            }
            return;
        }
        misses = 0;
        complete = a.result.complete();
        follow(a.result.toGoal());
    }

    private void follow(NavPath next) {
        path = next;
        steering.follow(next);
        List<Point> pts = next.points();
        List<Vec3> out = new ArrayList<>();
        List<Integer> to = new ArrayList<>();
        for (int i = 0; i < pts.size(); i++) {
            Point b = pts.get(i);
            if (i > 0 && next.moves().get(i) == Move.WALK) {
                Point a = pts.get(i - 1);
                int n = (int) Math.ceil(a.flatDistance(b));
                for (int k = 1; k < n; k++) {
                    double t = (double) k / n;
                    out.add(new Vec3(a.x() + (b.x() - a.x()) * t, a.y() + (b.y() - a.y()) * t, a.z() + (b.z() - a.z()) * t));
                    to.add(i);
                }
            }
            out.add(new Vec3(b.x(), b.y(), b.z()));
            to.add(i + 1);
        }
        dense = List.copyOf(out);
        nextPoint = to.stream().mapToInt(Integer::intValue).toArray();
        at = 0;
    }

    /** Moves the place on the path forward to the step nearest to the player. */
    private void place(Vec3 pos, int window) {
        double best = Double.MAX_VALUE;
        int end = Math.min(dense.size(), at + window);
        for (int i = at; i < end; i++) {
            double d = dense.get(i).distanceToSqr(pos);
            if (d < best) {
                best = d;
                at = i;
            }
        }
    }

    /** After a teleport: go on along the rest of the path, or plan again when it is not close. */
    private void rejoin(Vec3 pos) {
        place(pos, dense.size());
        if (dense.get(at).distanceTo(pos) > OFF_PATH) {
            dropPath();
            steering.reset();
            return;
        }
        List<Point> pts = new ArrayList<>();
        List<Move> moves = new ArrayList<>();
        Vec3 here = dense.get(at);
        pts.add(new Point(here.x, here.y, here.z));
        moves.add(Move.WALK);
        for (int i = nextPoint[at]; i < path.points().size(); i++) {
            pts.add(path.points().get(i));
            moves.add(path.moves().get(i));
        }
        steering.reset();
        follow(new NavPath(List.copyOf(pts), List.copyOf(moves), path.cost()));
    }

    /** A dry, harmless floor at most three blocks below. */
    private static boolean landing(Cells cells, BlockPos feet) {
        int bad = Cell.FLUID | Cell.HAZARD;
        for (int y = feet.getY(); y >= feet.getY() - 4; y--) {
            int f = cells.at(feet.getX(), y, feet.getZ());
            if ((f & Cell.LOADED) == 0 || (f & bad) != 0) return false;
            if ((f & Cell.COLL) != 0) return true;
        }
        return false;
    }

    private static void release(Minecraft mc) {
        mc.options.keyUp.setDown(false);
        mc.options.keyDown.setDown(false);
        mc.options.keyLeft.setDown(false);
        mc.options.keyRight.setDown(false);
        mc.options.keyJump.setDown(false);
        mc.options.keySprint.setDown(false);
        mc.options.keyShift.setDown(false);
    }
}
