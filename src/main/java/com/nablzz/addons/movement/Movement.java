package com.nablzz.addons.movement;

import com.nablzz.addons.NablzzScreen;

/** STUB, the movement agent fills this in. The movement setting of every macro; saved in config/nablzz_movement.properties. */
public final class Movement {
    private Movement() {}

    public static void init() {}

    /** Declares a macro's default (used until the player picks something). Call from Feature.init(). */
    public static void defaultMode(String featureId, MoveMode mode) {}

    public static MoveMode mode(String featureId) { return MoveMode.WALK; }

    public static void set(String featureId, MoveMode mode) {}

    /** Adds a "Movement" section (mode choice and its settings) to the current tab of a macro's settings. */
    public static void addSection(NablzzScreen.Builder ui, String featureId) {}

    public static void save() {}
}
