package com.nablzz.addons.flint.path;

/**
 * Read-only snapshot of the blocks around the player. Never changes after it is handed out, so the planner thread can
 * read it freely. Anything outside the snapshot is {@link #UNKNOWN}.
 */
public interface NavGrid {
    byte UNKNOWN = 0;
    /** Nothing to collide with (air, plants, torches). */
    byte AIR = 1;
    /** Collision top between 0.6 and 1.0: a normal block, stairs. Stand on it; getting up needs a jump. */
    byte SOLID = 2;
    /** Collision top at most 0.6 (slab, carpet, snow layer): stepped onto without jumping. */
    byte LOW = 3;
    /** Collision top above 1.0 (fence, wall): cannot be jumped, never a floor. */
    byte TALL = 4;
    /** Water or lava. */
    byte FLUID = 5;

    byte type(int x, int y, int z);

    /** Height of the collision top inside the cell, 0..1.5. 0 for AIR, FLUID and UNKNOWN. */
    double top(int x, int y, int z);

    /** Minable gravel (always also SOLID). It falls when the block below it is removed. */
    boolean gravel(int x, int y, int z);

    /** Hurts: lava, fire, cactus, magma, berry bush, campfire. */
    boolean hazard(int x, int y, int z);

    /** Slows: cobweb, soul sand, honey. */
    boolean slow(int x, int y, int z);
}
