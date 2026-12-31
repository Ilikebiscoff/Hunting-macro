package com.nablzz.addons.movement;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.function.Predicate;

/**
 * STUB, the movement agent fills this in. Teleports a macro along the path it was going to walk. One instance per macro.
 * It turns the camera, switches to the Aspect of the Void/End, clicks, and switches back by itself.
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

    public Mover(String featureId) {}

    /**
     * Call every tick before steering.
     *
     * @param ahead   feet positions still to be walked, nearest first, the last one is the goal
     * @param allowed extra rule for a landing place (feet block); true = fine
     */
    public Result tick(Minecraft mc, LocalPlayer p, List<Vec3> ahead, Predicate<BlockPos> allowed) { return Result.WALK; }

    /** Stop at once and release what it holds (macro stopped, new lobby, screen opened). */
    public void cancel(Minecraft mc) {}

    /** Short text for the HUD while BUSY. */
    public String status() { return ""; }
}
