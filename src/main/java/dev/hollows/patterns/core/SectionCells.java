package dev.hollows.patterns.core;

import java.util.Arrays;

/**
 * The blocks of interest in one 16x16x16 chunk section. Never modified after creation, so the worker thread can read
 * it while the client thread replaces it with a newer copy.
 *
 * @param codes   4096 entries in y, z, x order: 0 = not of interest, otherwise 1 + index into palette
 * @param palette block ids
 */
public record SectionCells(int x, int y, int z, byte[] codes, String[] palette) {
    public static final int SIZE = 4096;
    /** Codes are unsigned bytes and 0 is taken. */
    public static final int MAX_PALETTE = 255;

    public static int index(int x, int y, int z) {
        return (y & 15) << 8 | (z & 15) << 4 | x & 15;
    }

    /** Section coordinates in one long: 22 bits x, 22 bits z, 20 bits y. */
    public static long key(int sectionX, int sectionY, int sectionZ) {
        return (long) (sectionX & 0x3FFFFF) << 42 | (long) (sectionZ & 0x3FFFFF) << 20 | sectionY & 0xFFFFF;
    }

    public long key() {
        return key(x, y, z);
    }

    public boolean sameContent(SectionCells other) {
        return other != null && Arrays.equals(codes, other.codes) && Arrays.equals(palette, other.palette);
    }
}
