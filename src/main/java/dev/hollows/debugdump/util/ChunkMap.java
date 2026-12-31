package dev.hollows.debugdump.util;

/** Which chunks around the player are loaded, addressed by chunk offset from the player's chunk. */
public final class ChunkMap {
    private static final byte EMPTY = 1;
    private static final byte WITH_BLOCKS = 2;

    public record Ring(int radius, int loaded, int withBlocks, int total) {
    }

    private final int radius;
    private final byte[][] state;

    public ChunkMap(int radius) {
        this.radius = radius;
        this.state = new byte[radius * 2 + 1][radius * 2 + 1];
    }

    public int radius() {
        return radius;
    }

    public void setLoaded(int dx, int dz, boolean hasBlocks) {
        state[dx + radius][dz + radius] = hasBlocks ? WITH_BLOCKS : EMPTY;
    }

    public boolean isLoaded(int dx, int dz) {
        return Math.max(Math.abs(dx), Math.abs(dz)) <= radius && state[dx + radius][dz + radius] != 0;
    }

    /** Farthest loaded chunk in a direction, ignoring gaps; -1 if none, not even the player's chunk. */
    public int farthest(int stepX, int stepZ) {
        for (int i = radius; i >= 0; i--) {
            if (isLoaded(stepX * i, stepZ * i)) {
                return i;
            }
        }
        return -1;
    }

    /** Farthest chunk reachable from the player's chunk without crossing an unloaded one; -1 if none. */
    public int farthestContiguous(int stepX, int stepZ) {
        int i = 0;
        while (isLoaded(stepX * i, stepZ * i)) {
            i++;
        }
        return i - 1;
    }

    /** The square ring at the given Chebyshev radius. */
    public Ring ring(int r) {
        int loaded = 0;
        int withBlocks = 0;
        int total = 0;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != r) {
                    continue;
                }
                total++;
                byte cell = state[dx + radius][dz + radius];
                loaded += cell != 0 ? 1 : 0;
                withBlocks += cell == WITH_BLOCKS ? 1 : 0;
            }
        }
        return new Ring(r, loaded, withBlocks, total);
    }

    /** Outermost ring with any loaded chunk; -1 if nothing is loaded. */
    public int outermostRing() {
        for (int r = radius; r >= 0; r--) {
            if (ring(r).loaded() > 0) {
                return r;
            }
        }
        return -1;
    }

    /** North-up map: '#' has blocks, 'o' loaded but all air, '.' not loaded, 'P' the player. */
    public String ascii(int r) {
        StringBuilder out = new StringBuilder();
        for (int dz = -r; dz <= r; dz++) {
            for (int dx = -r; dx <= r; dx++) {
                byte cell = state[dx + radius][dz + radius];
                out.append(dx == 0 && dz == 0 ? 'P' : cell == WITH_BLOCKS ? '#' : cell == EMPTY ? 'o' : '.');
            }
            out.append('\n');
        }
        return out.toString();
    }
}
