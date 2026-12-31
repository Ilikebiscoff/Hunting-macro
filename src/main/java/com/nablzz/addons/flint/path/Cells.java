package com.nablzz.addons.flint.path;

import java.util.Arrays;

/**
 * Per-cell working memory of one search, allocated in 8x8x8 sections as they are touched, so the snapshot may have any
 * size and only visited parts cost time. Arrays are reused; {@link #reset} makes the content independent of earlier use.
 */
final class Cells {
    private static final int BITS = 9, SIZE = 1 << BITS, XZ = 64, Y = 32;
    private static final float UNSET = Float.NEGATIVE_INFINITY;

    private final int[] directory = new int[XZ * XZ * Y];
    private int[] slot = new int[0];
    private int ox, oy, oz, used;

    /** Standing height, NaN when not standable, or UNSET. */
    private float[] height = new float[0];
    /** Extra cost of being in the cell; valid once {@link #priced}. */
    float[] price = new float[0];
    boolean[] priced = new boolean[0];
    boolean[] frontier = new boolean[0];
    /** Extra cost put on cells by the request (avoid, obstacles). */
    float[] extra = new float[0];

    float[] dist = new float[0];
    int[] parent = new int[0];
    Move[] move = new Move[0];
    /** Range of the cell's moves in the list of {@link Search}; first is -1 until they are worked out. */
    int[] firstEdge = new int[0], lastEdge = new int[0];
    /** Search number that {@code dist} belongs to. */
    int[] run = new int[0];

    /** Gravel number + 1, 0 for none. */
    int[] gravel = new int[0];
    /** How many gravel blocks are close enough to a foot cell, seen or not. */
    int[] near = new int[0];
    /** Numbers of the gravel blocks seen from a foot cell, or null when not looked at yet. */
    int[][] seen = new int[0][];

    private Terrain terrain;

    void reset(Terrain terrain, Pos middle) {
        this.terrain = terrain;
        for (int i = 0; i < used; i++) directory[slot[i]] = 0;
        used = 0;
        ox = middle.x() - XZ * 4;
        oy = middle.y() - Y * 4;
        oz = middle.z() - XZ * 4;
    }

    /** Index of a cell, or -1 when it is too far away to matter. */
    int index(int x, int y, int z) {
        int bx = x - ox, by = y - oy, bz = z - oz;
        if (bx < 0 || by < 0 || bz < 0 || bx >= XZ * 8 || by >= Y * 8 || bz >= XZ * 8) return -1;
        int d = ((bx >> 3) * XZ + (bz >> 3)) * Y + (by >> 3);
        int section = directory[d];
        if (section == 0) section = directory[d] = allocate(d);
        return (section - 1) << BITS | (bx & 7) << 6 | (bz & 7) << 3 | by & 7;
    }

    /** How many cells from this height up, itself included, follow each other in memory. */
    int leftAbove(int y) {
        return 8 - (y - oy & 7);
    }

    int x(int i) {
        return ox + (slot[i >> BITS] / Y / XZ << 3 | i >> 6 & 7);
    }

    int y(int i) {
        return oy + (slot[i >> BITS] % Y << 3 | i & 7);
    }

    int z(int i) {
        return oz + (slot[i >> BITS] / Y % XZ << 3 | i >> 3 & 7);
    }

    float height(int x, int y, int z) {
        int i = index(x, y, z);
        return i < 0 ? Float.NaN : height(i, x, y, z);
    }

    float height(int i, int x, int y, int z) {
        float h = height[i];
        if (h == UNSET) h = height[i] = (float) terrain.stand(x, y, z);
        return h;
    }

    private int allocate(int d) {
        if (used == slot.length) grow(Math.max(64, used * 2));
        slot[used] = d;
        int from = used << BITS, to = from + SIZE;
        Arrays.fill(height, from, to, UNSET);
        Arrays.fill(priced, from, to, false);
        Arrays.fill(extra, from, to, 0);
        Arrays.fill(run, from, to, 0);
        Arrays.fill(firstEdge, from, to, -1);
        Arrays.fill(gravel, from, to, 0);
        Arrays.fill(near, from, to, 0);
        Arrays.fill(seen, from, to, null);
        return ++used;
    }

    private void grow(int sections) {
        int n = sections << BITS;
        slot = Arrays.copyOf(slot, sections);
        height = Arrays.copyOf(height, n);
        price = Arrays.copyOf(price, n);
        priced = Arrays.copyOf(priced, n);
        frontier = Arrays.copyOf(frontier, n);
        extra = Arrays.copyOf(extra, n);
        dist = Arrays.copyOf(dist, n);
        parent = Arrays.copyOf(parent, n);
        move = Arrays.copyOf(move, n);
        run = Arrays.copyOf(run, n);
        firstEdge = Arrays.copyOf(firstEdge, n);
        lastEdge = Arrays.copyOf(lastEdge, n);
        gravel = Arrays.copyOf(gravel, n);
        near = Arrays.copyOf(near, n);
        seen = Arrays.copyOf(seen, n);
    }
}
