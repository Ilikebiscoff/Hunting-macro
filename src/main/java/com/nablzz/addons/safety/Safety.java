package com.nablzz.addons.safety;

/** STUB, the safety agent fills this in. The signatures are the contract with the macros. */
public final class Safety {
    private Safety() {}

    public enum Event { TELEPORT, ROTATION, SLOT_CHANGE, CONTAINER, WORLD_CHANGE, LOW_HEALTH, DEATH, INVENTORY_FULL, DISCONNECT, NAME_IN_CHAT, AVOIDED_PLAYER, MACRO_PROBLEM }

    /** Registers events and the panic key. Called once from NablzzAddons before the features. */
    public static void init() {}

    /** A macro is about to be moved on purpose (warp command, etherwarp, lobby swap): no TELEPORT/ROTATION/WORLD_CHANGE for this long. */
    public static void expectTeleport(long ms) {}

    /** A macro is about to open a menu on purpose: no CONTAINER for this long. */
    public static void expectScreen(long ms) {}

    /** Something happened: if this event is switched on, stop every macro and alert the player. Returns true if it stopped them. */
    public static boolean trigger(Event event, String detail) { return false; }

    /** Panic key / button: stop everything now, release all keys. */
    public static void panic() {}

    /** Whether the shared reconnect may bring a macro back after a lost connection (never after a kick or ban). */
    public static boolean reconnectEnabled() { return true; }
}
