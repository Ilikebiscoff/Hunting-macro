package com.nablzz.addons.safety;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;

/**
 * Compares the player before and after a server packet was handled, so it needs no packet internals. The findings are
 * collected here and acted on by {@link Safety} at the start of the next client tick.
 */
public final class PacketWatch {
    private PacketWatch() {}

    /** After arriving in a world the server places and turns the player and sets the slot: not an event. */
    private static final long ARRIVE_MS = 5000;

    static final MoveWatch MOVES = new MoveWatch();
    /** The client thread, known after the first tick. */
    static volatile Thread clientThread;

    private static ClientLevel level;
    private static Vec3 pos;
    private static float yaw, pitch;
    private static int slot = -1;
    private static boolean menuExpected;

    static long screenUntil, arrivedAt;
    static boolean worldChanged, containerOpened;
    static String slotChange;

    private static boolean onClientThread() {
        return Thread.currentThread() == clientThread;
    }

    /** Notices a new world. Also called before a move packet, which can arrive before the next tick. */
    static void checkWorld(Minecraft mc, long now) {
        if (mc.level == null || mc.level == level) return;
        if (level != null && !MOVES.ignoring(now)) worldChanged = true;
        level = mc.level;
        arrivedAt = now;
        MOVES.clear();
        MOVES.ignoreUntil(now + ARRIVE_MS);
    }

    /** Forgets the world (disconnected), so that joining again is not a world change. */
    static void left() {
        level = null;
        clear();
    }

    /** Forgets findings (no macro running). */
    static void clear() {
        MOVES.clear();
        worldChanged = containerOpened = false;
        slotChange = null;
    }

    public static void beforeMove() {
        if (!onClientThread()) return;
        Minecraft mc = Minecraft.getInstance();
        checkWorld(mc, System.currentTimeMillis());
        pos = mc.player == null ? null : mc.player.position();
        if (pos == null) return;
        yaw = mc.player.getYRot();
        pitch = mc.player.getXRot();
    }

    public static void afterMove() {
        if (!onClientThread() || pos == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        MOVES.moved(mc.player.position().distanceTo(pos), MoveWatch.turned(yaw, pitch, mc.player.getYRot(), mc.player.getXRot()),
                System.currentTimeMillis(), SafetySettings.minBlocks, SafetySettings.minDegrees, SafetySettings.smallMoves);
        pos = null;
    }

    public static void beforeSlot() {
        if (!onClientThread()) return;
        Minecraft mc = Minecraft.getInstance();
        slot = mc.player == null ? -1 : mc.player.getInventory().getSelectedSlot();
    }

    public static void afterSlot() {
        if (!onClientThread() || slot < 0) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || MOVES.ignoring(System.currentTimeMillis())) return;
        int now = mc.player.getInventory().getSelectedSlot();
        if (now != slot) slotChange = "the server switched your hotbar from slot " + (slot + 1) + " to " + (now + 1);
        slot = -1;
    }

    public static void openScreen() {
        if (!onClientThread()) return;
        // a page that follows on a menu the macro opened belongs to it
        boolean follows = menuExpected && Minecraft.getInstance().gui.screen() instanceof AbstractContainerScreen<?>;
        menuExpected = follows || System.currentTimeMillis() < screenUntil;
        if (!menuExpected) containerOpened = true;
    }
}
