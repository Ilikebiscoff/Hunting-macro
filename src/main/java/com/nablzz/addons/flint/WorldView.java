package com.nablzz.addons.flint;

import com.nablzz.addons.flint.path.NavGrid;
import com.nablzz.addons.flint.path.Pos;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Compact copy of the blocks around the player, kept fresh a little every tick (at most {@link #BUDGET_NS}): the
 * sections next to the player all the time, the rest in turn. {@link #grid()} hands out a snapshot that never changes.
 */
final class WorldView {
    /** Chunks to each side, and sections up and down. */
    private static final int R = 6, V = 3;
    private static final int W = 2 * R + 1, H = 2 * V + 1;
    private static final long BUDGET_NS = 2_000_000;

    // a cell: bits 0-2 type, 3 gravel, 4 hazard, 5 slow, 8-13 top in 1/16
    private static final int GRAVEL = 8, HAZARD = 16, SLOW = 32;
    private static final short AIR_CELL = NavGrid.AIR;
    private static final Section EMPTY = new Section(filled(AIR_CELL), new short[0]);

    private static final Set<Block> HAZARDS = Set.of(Blocks.FIRE, Blocks.SOUL_FIRE, Blocks.CACTUS, Blocks.MAGMA_BLOCK,
            Blocks.CAMPFIRE, Blocks.SOUL_CAMPFIRE, Blocks.SWEET_BERRY_BUSH, Blocks.WITHER_ROSE, Blocks.POWDER_SNOW);
    private static final Set<Block> SLOWS = Set.of(Blocks.COBWEB, Blocks.SOUL_SAND, Blocks.HONEY_BLOCK);

    private record Section(short[] cells, short[] gravel) {}

    private final Map<BlockState, Short> known = new IdentityHashMap<>();
    private Section[] sections = new Section[W * H * W];
    private int cx, cy, cz, next;
    private ClientLevel level;
    private int filled;

    void clear() {
        sections = new Section[W * H * W];
        level = null;
        filled = next = 0;
    }

    /** True once every loaded section around the player has been read. */
    boolean ready() {
        return filled >= sections.length;
    }

    void tick(ClientLevel lv, BlockPos at) {
        int nx = at.getX() >> 4, ny = at.getY() >> 4, nz = at.getZ() >> 4;
        if (lv != level) {
            clear();
            level = lv;
            cx = nx;
            cy = ny;
            cz = nz;
        } else if (nx != cx || ny != cy || nz != cz) {
            move(nx, ny, nz);
        }
        long end = System.nanoTime() + BUDGET_NS;
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++)
                for (int dy = -1; dy <= 1; dy++) read(R + dx, V + dy, R + dz);
        for (int n = 0; n < sections.length && System.nanoTime() < end; n++) {
            int i = next;
            next = (next + 1) % sections.length;
            read(i / (H * W), (i / W) % H, i % W);
            if (filled < sections.length) filled++;
        }
    }

    private static int index(int x, int y, int z) {
        return (x * H + y) * W + z;
    }

    private void move(int nx, int ny, int nz) {
        Section[] old = sections;
        sections = new Section[old.length];
        for (int x = 0; x < W; x++)
            for (int y = 0; y < H; y++)
                for (int z = 0; z < W; z++) {
                    int ox = x + nx - cx, oy = y + ny - cy, oz = z + nz - cz;
                    if (ox >= 0 && oy >= 0 && oz >= 0 && ox < W && oy < H && oz < W) sections[index(x, y, z)] = old[index(ox, oy, oz)];
                }
        cx = nx;
        cy = ny;
        cz = nz;
    }

    private void read(int x, int y, int z) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(cx - R + x, cz - R + z);
        int i = index(x, y, z);
        int sy = cy - V + y - level.getMinSectionY();
        if (chunk == null || chunk.isEmpty()) sections[i] = null;
        else if (sy < 0 || sy >= chunk.getSections().length || chunk.getSections()[sy].hasOnlyAir()) sections[i] = EMPTY;
        else sections[i] = copy(chunk.getSections()[sy]);
    }

    private Section copy(LevelChunkSection s) {
        short[] c = new short[4096];
        short[] g = new short[64];
        int n = 0;
        for (int i = 0; i < 4096; i++) {
            BlockState st = s.getBlockState(i & 15, i >> 8, (i >> 4) & 15);
            Short v = known.get(st);
            if (v == null) known.put(st, v = classify(st));
            c[i] = v;
            if ((v & GRAVEL) != 0) {
                if (n == g.length) g = java.util.Arrays.copyOf(g, n * 2);
                g[n++] = (short) i;
            }
        }
        return new Section(c, java.util.Arrays.copyOf(g, n));
    }

    private static short classify(BlockState st) {
        int flags = (st.is(Blocks.GRAVEL) ? GRAVEL : 0) | (HAZARDS.contains(st.getBlock()) ? HAZARD : 0)
                | (SLOWS.contains(st.getBlock()) ? SLOW : 0);
        if (!st.getFluidState().isEmpty()) return (short) (NavGrid.FLUID | flags | (st.getFluidState().is(FluidTags.LAVA) ? HAZARD : 0));
        var shape = st.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        if (shape.isEmpty()) return (short) (NavGrid.AIR | flags);
        double top = shape.max(Direction.Axis.Y);
        byte type = top > 1.01 ? NavGrid.TALL : top <= 0.6 ? NavGrid.LOW : NavGrid.SOLID;
        return (short) (type | flags | (int) Math.round(Math.min(1.5, top) * 16) << 8);
    }

    private static short[] filled(short v) {
        short[] a = new short[4096];
        java.util.Arrays.fill(a, v);
        return a;
    }

    Grid grid() {
        return new Grid(sections.clone(), (cx - R) << 4, (cy - V) << 4, (cz - R) << 4);
    }

    /** Immutable snapshot. */
    record Grid(Section[] sections, int ox, int oy, int oz) implements NavGrid {
        private int cell(int x, int y, int z) {
            int lx = x - ox, ly = y - oy, lz = z - oz;
            if (lx < 0 || ly < 0 || lz < 0 || lx >= W << 4 || ly >= H << 4 || lz >= W << 4) return UNKNOWN;
            Section s = sections[index(lx >> 4, ly >> 4, lz >> 4)];
            return s == null ? UNKNOWN : s.cells[(ly & 15) << 8 | (lz & 15) << 4 | (lx & 15)];
        }

        @Override
        public byte type(int x, int y, int z) {
            return (byte) (cell(x, y, z) & 7);
        }

        @Override
        public double top(int x, int y, int z) {
            return (cell(x, y, z) >> 8) / 16.0;
        }

        @Override
        public boolean gravel(int x, int y, int z) {
            return (cell(x, y, z) & GRAVEL) != 0;
        }

        @Override
        public boolean hazard(int x, int y, int z) {
            return (cell(x, y, z) & HAZARD) != 0;
        }

        @Override
        public boolean slow(int x, int y, int z) {
            return (cell(x, y, z) & SLOW) != 0;
        }

        /** Some side touches air, so it can be seen from somewhere. */
        boolean exposed(int x, int y, int z) {
            return type(x + 1, y, z) == AIR || type(x - 1, y, z) == AIR || type(x, y + 1, z) == AIR
                    || type(x, y - 1, z) == AIR || type(x, y, z + 1) == AIR || type(x, y, z - 1) == AIR;
        }

        private interface Visitor {
            void at(int x, int y, int z);
        }

        private void eachGravel(Visitor v) {
            for (int i = 0; i < sections.length; i++) {
                Section s = sections[i];
                if (s == null || s.gravel.length == 0) continue;
                int bx = ox + (i / (H * W) << 4), by = oy + ((i / W) % H << 4), bz = oz + (i % W << 4);
                for (short g : s.gravel) {
                    int x = bx + (g & 15), y = by + (g >> 8), z = bz + ((g >> 4) & 15);
                    if (Config.inMines(x, y, z)) v.at(x, y, z);
                }
            }
        }

        /** All gravel of the mines in loaded chunks. */
        int countGravel() {
            int[] n = {0};
            eachGravel((x, y, z) -> n[0]++);
            return n[0];
        }

        /** Gravel with an open side within {@code radius} blocks sideways of a point. */
        List<Pos> exposedGravel(double px, double pz, double radius) {
            List<Pos> out = new ArrayList<>();
            eachGravel((x, y, z) -> {
                if (Math.abs(x + 0.5 - px) <= radius && Math.abs(z + 0.5 - pz) <= radius && exposed(x, y, z)) out.add(new Pos(x, y, z));
            });
            return out;
        }
    }
}
