package com.nablzz.addons.movement;

import com.nablzz.addons.movement.PathLine.P;
import com.nablzz.addons.mudworm.Etherwarp;
import com.nablzz.addons.mudworm.path.Cell;
import com.nablzz.addons.mudworm.path.Cells;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** Finds the item and the best landing place for both kinds of teleport. The etherwarp rules are the ones of {@link Etherwarp}. */
final class Teleports {
    /** How many etherwarp targets get the (more expensive) ray check in one search. */
    private static final int TRIES = 60;
    private static final int[] HEIGHTS = {0, -1, 1, -2, 2};
    private static final float MAX_PITCH = 30f;

    /** One planned teleport. {@code target} is the block to look at (etherwarp only), {@code feet} where we should stand. */
    record Hop(boolean ether, BlockPos target, BlockPos feet, float yaw, float pitch, double gain) {}

    private Teleports() {}

    /** Hotbar slot of an Aspect of the Void / End (with Ether Transmission if {@code ether}), or -1. */
    static int slot(LocalPlayer p, boolean ether) {
        for (int i = 0; i < 9; i++) {
            ItemStack st = p.getInventory().getItem(i);
            if (st.isEmpty() || ether && !Etherwarp.hasEther(st)) continue;
            String name = st.getHoverName().getString().toLowerCase(Locale.ROOT);
            if (name.contains("aspect of the void") || name.contains("aspect of the end")) return i;
        }
        return -1;
    }

    static int instantRange(ItemStack st) {
        CustomData cd = st.get(DataComponents.CUSTOM_DATA);
        return InstantSim.range(cd == null ? 0 : cd.copyTag().getIntOr("tuned_transmission", 0));
    }

    static P feet(LocalPlayer p) {
        return new P(p.getX(), p.getY(), p.getZ());
    }

    static Vec3 sneakEye(LocalPlayer p) {
        return new Vec3(p.getX(), p.getY() + Etherwarp.SNEAK_EYE, p.getZ());
    }

    /** The world, remembering what it looked up (one search asks for the same blocks many times). */
    static Cells cells(Level level) {
        Cell.Live live = new Cell.Live(level);
        Map<Long, Short> seen = new HashMap<>();
        return (x, y, z) -> seen.computeIfAbsent(BlockPos.asLong(x, y, z), k -> live.at(x, y, z));
    }

    /** The block the feet are in. */
    static BlockPos block(P p) {
        return new BlockPos((int) Math.floor(p.x()), (int) Math.floor(p.y()), (int) Math.floor(p.z()));
    }

    // ---- etherwarp --------------------------------------------------------------------------------------

    /**
     * The furthest place on the path an etherwarp can reach, or null.
     *
     * @param min / max if max is above 0, places this far around the goal are tried first
     */
    static Hop ether(Cells c, LocalPlayer p, int slot, PathLine path, double min, double max, Predicate<BlockPos> ok) {
        Vec3 eye = sneakEye(p);
        double range = Etherwarp.range(p.getInventory().getItem(slot));
        if (max > 0 && path.complete) {
            Hop h = aroundGoal(c, eye, range, path, min, max, ok);
            if (h != null) return h;
        }
        Set<Long> tried = new HashSet<>();
        int[] tries = {TRIES};
        for (int i = path.size() - 1; i > 0 && tries[0] > 0; i--) {
            Hop h = column(c, eye, range, path, i, 0, 0, ok, tried, tries);
            if (h != null) return h;
        }
        tries[0] = TRIES / 2;
        for (int i = path.size() - 1; i > 0 && tries[0] > 0; i -= 3) { // nothing on the path itself: next to it
            for (int k = 0; k < 9; k++) {
                if (k == 4) continue;
                Hop h = column(c, eye, range, path, i, k % 3 - 1, k / 3 - 1, ok, tried, tries);
                if (h != null) return h;
            }
        }
        return null;
    }

    private static Hop column(Cells c, Vec3 eye, double range, PathLine path, int i, int dx, int dz, Predicate<BlockPos> ok,
                              Set<Long> tried, int[] tries) {
        P at = path.at(i);
        int x = (int) Math.floor(at.x()) + dx, y = (int) Math.floor(at.y() + 0.01) - 1, z = (int) Math.floor(at.z()) + dz;
        for (int h : HEIGHTS) {
            BlockPos target = new BlockPos(x, y + h, z);
            if (tries[0] <= 0) return null;
            if (eye.distanceTo(Vec3.atCenterOf(target)) > range || !tried.add(target.asLong())) continue;
            double gain = path.gainAt(i, new P(x + 0.5, y + h + 1, z + 0.5));
            if (gain < Choice.ETHER_GAIN || !etherOk(c, target, ok)) continue;
            tries[0]--;
            Etherwarp.Shot s = Etherwarp.shot(c, eye, target, range);
            if (s != null) return new Hop(true, target, target.above(), s.yaw(), s.pitch(), gain);
        }
        return null;
    }

    private record Spot(BlockPos target, double toGoal) {}

    private static Hop aroundGoal(Cells c, Vec3 eye, double range, PathLine path, double min, double max, Predicate<BlockPos> ok) {
        P g = path.goal();
        int r = (int) Math.ceil(max), gx = (int) Math.floor(g.x()), gy = (int) Math.floor(g.y()) - 1, gz = (int) Math.floor(g.z());
        List<Spot> spots = new ArrayList<>();
        for (int x = gx - r; x <= gx + r; x++) {
            for (int z = gz - r; z <= gz + r; z++) {
                for (int y = gy + 3; y >= gy - 6; y--) {
                    double d = g.dist(new P(x + 0.5, y + 1, z + 0.5));
                    if (d < min || d > max || path.total() - d < Choice.ETHER_GAIN) continue;
                    BlockPos target = new BlockPos(x, y, z);
                    if (eye.distanceTo(Vec3.atCenterOf(target)) > range || !etherOk(c, target, ok)) continue;
                    spots.add(new Spot(target, d));
                }
            }
        }
        spots.sort(Comparator.comparingDouble(Spot::toGoal));
        for (int i = 0; i < Math.min(80, spots.size()); i++) {
            Spot q = spots.get(i);
            Etherwarp.Shot s = Etherwarp.shot(c, eye, q.target, range);
            if (s != null) return new Hop(true, q.target, q.target.above(), s.yaw(), s.pitch(), path.total() - q.toGoal);
        }
        return null;
    }

    /** A block we may land on: free above, nothing that burns next to it, and allowed by the macro. */
    static boolean etherOk(Cells c, BlockPos target, Predicate<BlockPos> ok) {
        int x = target.getX(), y = target.getY(), z = target.getZ();
        if (!Etherwarp.validTarget(c, x, y, z) || !ok.test(target.above())) return false;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (((c.at(x + dx, y, z + dz) | c.at(x + dx, y + 1, z + dz)) & Cell.HAZARD) != 0) return false;
            }
        }
        return true;
    }

    // ---- instant transmission ---------------------------------------------------------------------------

    /** The direction along the path that saves the most, or null. */
    static Hop instant(Cells c, P from, int range, PathLine path, Predicate<BlockPos> ok) {
        Hop best = null;
        for (int i = 1; i < path.size(); i++) {
            P q = path.at(i);
            double flat = q.flat(from);
            if (flat < 4) continue;
            if (from.dist(q) > range + 4) break;
            float yaw = (float) Math.toDegrees(Math.atan2(q.z() - from.z(), q.x() - from.x())) - 90f;
            float pitch = (float) -Math.toDegrees(Math.atan2(q.y() - from.y(), flat));
            if (Math.abs(pitch) > MAX_PITCH) continue;
            Hop h = instantAt(c, from, yaw, pitch, range, path, ok);
            if (h != null && (best == null || h.gain > best.gain + 0.01)) best = h;
        }
        return best;
    }

    /** What a click with these angles does; null when it is not safe, not on the path or not worth it. */
    static Hop instantAt(Cells c, P from, float yaw, float pitch, int range, PathLine path, Predicate<BlockPos> ok) {
        InstantSim.Landing l = InstantSim.run(c, from, yaw, pitch, range);
        if (l == null || path.pastGoal(from, l.feet())) return null;
        double gain = path.gain(l.feet());
        if (gain < Choice.INSTANT_GAIN) return null;
        BlockPos feet = block(l.feet());
        return ok.test(feet) ? new Hop(false, null, feet, yaw, pitch, gain) : null;
    }
}
