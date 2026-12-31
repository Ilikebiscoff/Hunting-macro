package dev.hollows.debugdump;

import dev.hollows.debugdump.util.BlockGrid;
import dev.hollows.debugdump.util.BlockReport;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** Copies a cube of blocks a few columns per tick, then analyses and writes it on a worker thread. */
final class BlockScan {
    static final int DEFAULT_RADIUS = 24;
    static final int MAX_RADIUS = 64;
    static final int WARN_RADIUS = 40;
    private static final int BLOCKS_PER_TICK = 32_768;

    private final ClientLevel level;
    private final DumpFiles files;
    private final DumpHeader header;
    private final BlockPos center;
    private final int radius;
    private final BlockGrid grid;
    private final Map<Block, String> ids = new IdentityHashMap<>();
    private final int side;
    private int nextColumn;

    BlockScan(Minecraft client, DumpFiles files, int radius) {
        this.level = client.level;
        this.files = files;
        this.header = DumpHeader.capture(client);
        this.center = client.player.blockPosition();
        this.radius = radius;
        this.side = radius * 2 + 1;
        // Clamped so that a player above or below the world still gets a one-layer grid.
        int minY = Math.clamp(center.getY() - radius, level.getMinY(), level.getMaxY());
        int maxY = Math.clamp(center.getY() + radius, minY, level.getMaxY());
        this.grid = new BlockGrid(center.getX() - radius, minY, center.getZ() - radius, side, maxY - minY + 1, side);
    }

    boolean isFor(ClientLevel current) {
        return level == current;
    }

    /** Reads the next batch; true once every column has been read. */
    boolean step() {
        int columns = Math.max(1, BLOCKS_PER_TICK / (grid.maxY() - grid.minY() + 1));
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < columns && nextColumn < side * side; i++, nextColumn++) {
            int x = center.getX() - radius + nextColumn / side;
            int z = center.getZ() - radius + nextColumn % side;
            LevelChunk chunk = level.getChunkSource().getChunk(x >> 4, z >> 4, ChunkStatus.FULL, false);
            if (chunk == null) {
                continue;
            }
            for (int y = grid.minY(); y <= grid.maxY(); y++) {
                grid.set(x, y, z, id(chunk.getBlockState(pos.set(x, y, z))));
            }
        }
        return nextColumn >= side * side;
    }

    CompletableFuture<Void> write() {
        return CompletableFuture.runAsync(() -> {
            BlockReport report = new BlockReport(grid, center.getX(), center.getY(), center.getZ(), radius);
            try {
                files.write("blocks.txt", header.comments() + report.text());
                files.write("blocks-by-y.csv", header.comments() + report.csv());
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    DumpFiles files() {
        return files;
    }

    private String id(BlockState state) {
        return state.isAir() ? BlockGrid.AIR
                : ids.computeIfAbsent(state.getBlock(), block -> BuiltInRegistries.BLOCK.getKey(block).toString());
    }
}
