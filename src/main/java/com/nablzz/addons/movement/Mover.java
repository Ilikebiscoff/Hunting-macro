package com.nablzz.addons.movement;

import com.nablzz.addons.Notify;
import com.nablzz.addons.arcade.Arcade;
import com.nablzz.addons.movement.PathLine.P;
import com.nablzz.addons.mudworm.Etherwarp;
import com.nablzz.addons.mudworm.path.Cells;
import com.nablzz.addons.safety.Safety;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Teleports a macro along the path it was going to walk. One instance per macro. It turns the camera, switches to the
 * Aspect of the Void/End, clicks, and switches back by itself. Client thread only.
 */
public final class Mover {
    public enum Result {
        /** Nothing to teleport: walk this tick as usual. */
        WALK,
        /** Aiming / clicking / waiting: the macro must not touch the camera, the hotbar or any key this tick. */
        BUSY,
        /** Just teleported: position changed, find your place on the path again or plan a new one. */
        MOVED
    }

    private static final long LINE_UP_MS = 5000, ANSWER_MS = 1500, PAUSE_MS = 30_000, AVOID_MS = 120_000, SEARCH_MS = 500;
    /** A new run: nobody asked for this long. */
    private static final long IDLE_MS = 30_000;

    /** The mover that holds the camera and keys right now. */
    private static Mover active;

    private final String id;
    private double goalMin, goalMax;

    // the teleport being done
    private Teleports.Hop hop;
    private PathLine path;
    private Predicate<BlockPos> ok = b -> true;
    private int slot, oldSlot;
    private long since, slotAt, sneakSince, clickAt, lastTurnNs;
    private boolean stood;
    private Vec3 from;

    // between teleports; index 0 = etherwarp, 1 = instant transmission
    private final int[] fails = new int[2];
    private final long[] offUntil = new long[2];
    private final Map<Long, Long> avoid = new HashMap<>();
    private Level level;
    private long lastTick, nextSearch;
    private boolean hinted;
    private Vec3 lastPos;
    private double walkSpeed = 5.6;

    public Mover(String featureId) {
        id = featureId;
    }

    /**
     * For macros that only need to get near the goal (a mob): etherwarps try places {@code min} to {@code max} blocks from
     * the last path point first, nearest first. The path may then be just the goal itself. 0, 0 switches it off.
     */
    public Mover aroundGoal(double min, double max) {
        goalMin = min;
        goalMax = max;
        return this;
    }

    /** Forget failures and hints. Call when the macro starts. */
    public void reset() {
        fails[0] = fails[1] = 0;
        offUntil[0] = offUntil[1] = 0;
        avoid.clear();
        nextSearch = 0;
        hinted = false;
        lastPos = null;
    }

    /** True while a teleport is being done: the macro must not run its own camera code either (the per-frame aim). */
    public boolean busy() {
        return hop != null;
    }

    /**
     * Call every tick before steering.
     *
     * @param ahead   feet positions still to be walked, nearest first, the last one is the goal
     * @param allowed extra rule for a landing place (feet block); true = fine
     */
    public Result tick(Minecraft mc, LocalPlayer p, List<Vec3> ahead, Predicate<BlockPos> allowed) {
        long now = System.currentTimeMillis();
        if (now - lastTick > IDLE_MS) reset();
        lastTick = now;
        if (p == null || mc.level == null || mc.gameMode == null || mc.level != level || screenOpen(mc)) {
            cancel(mc);
            if (mc.level != level) avoid.clear();
            level = mc.level;
            lastPos = null;
            return Result.WALK;
        }
        if (hop != null) return step(mc, p, now);
        measure(p);
        MoveMode mode = Movement.mode(id);
        if (mode == MoveMode.WALK || now < nextSearch || ahead == null || ahead.isEmpty()) return Result.WALK;
        if (!p.onGround() || now - Movement.noManaAt < Movement.manaWait(id) * 1000L) return Result.WALK;
        nextSearch = now + SEARCH_MS; // a search that found nothing is not repeated every tick
        return search(mc, p, now, mode, ahead, allowed) ? Result.BUSY : Result.WALK;
    }

    /** Stop at once and release what it holds (macro stopped, new lobby, screen opened). */
    public void cancel(Minecraft mc) {
        if (hop != null) finish(mc);
    }

    /** Short text for the HUD while BUSY. */
    public String status() {
        if (hop == null) return "";
        return (hop.ether() ? "Etherwarp: " : "Instant transmission: ") + (clickAt == 0 ? "aiming" : "teleporting");
    }

    // ---- choosing ---------------------------------------------------------------------------------------

    private boolean search(Minecraft mc, LocalPlayer p, long now, MoveMode mode, List<Vec3> ahead, Predicate<BlockPos> allowed) {
        int es = mode.ether() ? Teleports.slot(p, true) : -1;
        int is = mode.instant() ? es >= 0 ? es : Teleports.slot(p, false) : -1;
        if (es < 0 && is < 0) {
            if (!hinted) {
                Notify.msg(mode == MoveMode.ETHERWARP
                        ? "No Aspect of the Void with Ether Transmission in the hotbar - walking."
                        : "No Aspect of the Void or End in the hotbar - walking.");
            }
            hinted = true;
            return false;
        }

        P feet = Teleports.feet(p);
        List<P> points = new ArrayList<>(ahead.size());
        for (Vec3 v : ahead) points.add(new P(v.x, v.y, v.z));
        PathLine line = new PathLine(feet, points);
        boolean tryEther = es >= 0 && now >= offUntil[0] && line.total() >= Movement.etherMin(id);
        boolean tryInstant = is >= 0 && now >= offUntil[1] && line.total() >= Movement.instantMin(id);
        if (!tryEther && !tryInstant) return false;

        avoid.values().removeIf(until -> now >= until);
        Predicate<BlockPos> fine = b -> !avoid.containsKey(b.asLong()) && (allowed == null || allowed.test(b));
        Cells cells = Teleports.cells(mc.level);
        Teleports.Hop e = tryEther ? Teleports.ether(cells, p, es, line, goalMin, goalMax, fine) : null;
        Teleports.Hop i = tryInstant
                ? Teleports.instant(cells, feet, Teleports.instantRange(p.getInventory().getItem(is)), line, fine) : null;
        MoveMode pick = Choice.pick(mode, e == null ? 0 : e.gain(), i == null ? 0 : i.gain(), walkSpeed,
                turnTo(p, e), turnTo(p, i), Movement.turnSpeed(id));
        if (pick == MoveMode.WALK) return false;

        if (active != null && active != this) active.cancel(mc);
        active = this;
        hop = pick == MoveMode.ETHERWARP ? e : i;
        path = line;
        ok = fine;
        slot = hop.ether() ? es : is;
        oldSlot = p.getInventory().getSelectedSlot();
        since = now;
        slotAt = sneakSince = clickAt = 0;
        stood = false;
        lastTurnNs = System.nanoTime();
        stopKeys(mc);
        return true;
    }

    private static double turnTo(LocalPlayer p, Teleports.Hop h) {
        return h == null ? 0 : Choice.angle(p.getYRot(), p.getXRot(), h.yaw(), h.pitch());
    }

    // ---- doing ------------------------------------------------------------------------------------------

    private Result step(Minecraft mc, LocalPlayer p, long now) {
        stopKeys(mc);
        if (clickAt != 0) return answer(mc, p, now);
        if (Teleports.slot(p, hop.ether()) < 0 || now - since > LINE_UP_MS || now - Movement.noManaAt < 1000) return giveUp(mc, now, false);

        if (p.getInventory().getSelectedSlot() != slot) {
            if (slotAt == 0 || now - slotAt >= 150) {
                p.getInventory().setSelectedSlot(slot);
                slotAt = now;
            }
            return Result.BUSY;
        }
        hold(mc.options.keyShift, hop.ether());
        if (p.isShiftKeyDown() != hop.ether()) sneakSince = 0;
        else if (sneakSince == 0) sneakSince = now;
        turn(p);

        boolean still = p.onGround() && p.getDeltaMovement().horizontalDistanceSqr() < (hop.ether() ? 1.0E-4 : 2.5E-3);
        boolean sneakOk = sneakSince != 0 && now - sneakSince >= (hop.ether() ? 200 : 100);
        if (!still || !sneakOk || now - slotAt < 200) return Result.BUSY;

        if (hop.ether() && !stood) { // we slid a little while stopping: aim again from the final place
            stood = true;
            Etherwarp.Shot s = Etherwarp.shot(Teleports.cells(mc.level), Teleports.sneakEye(p), hop.target(), etherRange(p));
            if (s == null) return giveUp(mc, now, true);
            hop = new Teleports.Hop(true, hop.target(), hop.feet(), s.yaw(), s.pitch(), hop.gain());
        }
        if (turnTo(p, hop) > (hop.ether() ? 0.05 : 0.5)) return Result.BUSY;

        // the click with the real camera must still end on a good place
        Cells cells = Teleports.cells(mc.level);
        if (hop.ether()) {
            Vec3 eye = Teleports.sneakEye(p);
            double range = etherRange(p);
            BlockPos hit = Etherwarp.predict(cells, eye, p.getYRot(), p.getXRot(), range);
            if (hit == null || hit.distSqr(hop.target()) > 4.0 || !Teleports.etherOk(cells, hit, ok)
                    || !Etherwarp.coneSafe(cells, eye, p.getYRot(), p.getXRot(), range)) return giveUp(mc, now, true);
        } else {
            int range = Teleports.instantRange(p.getInventory().getItem(slot));
            Teleports.Hop h = Teleports.instantAt(cells, Teleports.feet(p), p.getYRot(), p.getXRot(), range, path, ok);
            if (h == null) return giveUp(mc, now, true);
            hop = h;
        }
        from = p.position();
        clickAt = now;
        Safety.expectTeleport(ANSWER_MS);
        mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
        return Result.BUSY;
    }

    /** After the click: did we move? */
    private Result answer(Minecraft mc, LocalPlayer p, long now) {
        int kind = hop.ether() ? 0 : 1;
        if (p.position().distanceTo(from) > 1.5) {
            fails[kind] = 0;
            nextSearch = now + 100;
            finish(mc);
            return Result.MOVED;
        }
        if (Movement.noManaAt >= clickAt) return giveUp(mc, now, false);
        boolean blocked = Movement.blockedAt >= clickAt;
        if (!blocked && now - clickAt <= ANSWER_MS) return Result.BUSY;
        if (++fails[kind] >= 3) {
            fails[kind] = 0;
            offUntil[kind] = now + PAUSE_MS;
            Notify.msg((kind == 0 ? "Etherwarp" : "Instant transmission") + " failed 3 times ("
                    + (blocked ? "blocks in the way" : "nothing happened") + ") - not used for 30 s.");
        }
        return giveUp(mc, now, true);
    }

    private Result giveUp(Minecraft mc, long now, boolean badPlace) {
        if (badPlace) avoid.put(hop.feet().asLong(), now + AVOID_MS);
        nextSearch = now + SEARCH_MS;
        finish(mc);
        return Result.WALK;
    }

    /** Lets go of everything and takes the old item back. */
    private void finish(Minecraft mc) {
        hop = null;
        path = null;
        clickAt = 0;
        lastPos = null;
        if (active == this) active = null;
        stopKeys(mc);
        hold(mc.options.keyShift, false);
        LocalPlayer p = mc.player;
        if (p != null && p.getInventory().getSelectedSlot() == slot && oldSlot != slot) p.getInventory().setSelectedSlot(oldSlot);
    }

    private double etherRange(LocalPlayer p) {
        return Etherwarp.range(p.getInventory().getItem(slot));
    }

    /** Turns straight to the target, no faster than the setting. */
    private void turn(LocalPlayer p) {
        long ns = System.nanoTime();
        float dt = Math.min(0.1f, (ns - lastTurnNs) / 1e9f);
        lastTurnNs = ns;
        float[] a = Choice.turn(p.getYRot(), p.getXRot(), hop.yaw(), hop.pitch(), Movement.turnSpeed(id) * dt);
        p.setYRot(a[0]);
        p.setXRot(a[1]);
    }

    /** How fast this macro really walks (blocks per second), for the mix. */
    private void measure(LocalPlayer p) {
        Vec3 at = p.position();
        if (lastPos != null) {
            double d = Math.hypot(at.x - lastPos.x, at.z - lastPos.z);
            if (d > 0.1 && d < 1.6) walkSpeed += (Math.max(4.3, d * 20) - walkSpeed) * 0.05;
        }
        lastPos = at;
    }

    private static boolean screenOpen(Minecraft mc) {
        return mc.gui.screen() != null && !Arcade.isArcade(mc.gui.screen());
    }

    private static void stopKeys(Minecraft mc) {
        for (KeyMapping k : new KeyMapping[]{mc.options.keyUp, mc.options.keyDown, mc.options.keyLeft, mc.options.keyRight,
                mc.options.keyJump, mc.options.keySprint, mc.options.keyAttack, mc.options.keyUse}) hold(k, false);
    }

    /** Also right for keys set to "toggle", where a second press releases. */
    private static void hold(KeyMapping k, boolean down) {
        if (k.isDown() == down) return;
        k.setDown(down);
        if (k.isDown() != down) k.setDown(true);
    }

    // ---- called by Movement -----------------------------------------------------------------------------

    /** Every rendered frame, so the camera turns smoothly. */
    static void frame(Minecraft mc) {
        Mover m = active;
        if (m == null || m.hop == null || m.clickAt != 0 || mc.player == null || screenOpen(mc)) return;
        if (mc.player.getInventory().getSelectedSlot() == m.slot) m.turn(mc.player);
        else m.lastTurnNs = System.nanoTime();
    }

    /** Every client tick: if the macro stopped asking (stopped, panic key), let go of the keys. */
    static void watchdog(Minecraft mc) {
        Mover m = active;
        if (m != null && (System.currentTimeMillis() - m.lastTick > 1000 || mc.player == null)) m.cancel(mc);
    }
}
