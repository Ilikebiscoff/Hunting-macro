package com.nablzz.addons.flint.path.sim;

import com.nablzz.addons.flint.path.NavGrid;

/** The block kinds the simulator knows, with the way the real game shapes them. */
public enum Kind {
    UNKNOWN('?', NavGrid.UNKNOWN, 1.0),
    AIR('.', NavGrid.AIR, 0),
    STONE('#', NavGrid.SOLID, 1.0),
    GRAVEL('g', NavGrid.SOLID, 1.0),
    SLAB('_', NavGrid.LOW, 0.5),
    /** Stairs; the arrow points to the high side. Walked up from the low side without jumping. */
    STAIR_E('>', NavGrid.SOLID, 1.0),
    STAIR_W('<', NavGrid.SOLID, 1.0),
    STAIR_N('^', NavGrid.SOLID, 1.0),
    STAIR_S('v', NavGrid.SOLID, 1.0),
    /** Fence: 1.5 high to collide with, joined to solid neighbours. */
    FENCE('f', NavGrid.TALL, 1.5),
    WATER('~', NavGrid.FLUID, 0),
    LAVA('L', NavGrid.FLUID, 0),
    CACTUS('c', NavGrid.SOLID, 0.9375),
    MAGMA('m', NavGrid.SOLID, 1.0),
    COBWEB('w', NavGrid.AIR, 0),
    SOUL_SAND('s', NavGrid.SOLID, 0.875);

    static final Kind[] ALL = values();

    public final char symbol;
    public final byte type;
    public final double top;

    Kind(char symbol, byte type, double top) {
        this.symbol = symbol;
        this.type = type;
        this.top = top;
    }

    /** Fills the whole cell, so a player stuck in it is pushed out and a fence joins to it. */
    public boolean full() {
        return this == UNKNOWN || this == STONE || this == GRAVEL || this == MAGMA;
    }

    public boolean fluid() {
        return type == NavGrid.FLUID;
    }

    public boolean hazard() {
        return this == LAVA || this == CACTUS || this == MAGMA;
    }

    public boolean slow() {
        return this == COBWEB || this == SOUL_SAND;
    }

    /** A falling block passes through it and takes its place. */
    public boolean replaceable() {
        return this == AIR || fluid();
    }

    public static Kind of(char c) {
        if (c == ' ' || c == 'S' || c == 'E') return AIR;
        for (Kind k : ALL) if (k.symbol == c) return k;
        throw new IllegalArgumentException("No block kind for '" + c + "'");
    }
}
