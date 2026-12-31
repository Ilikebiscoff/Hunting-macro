package dev.hollows.debugdump;

import dev.hollows.debugdump.util.ChunkMap;
import dev.hollows.debugdump.util.TextUtil;
import java.io.IOException;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;

final class ChunkDumper {
    private enum Direction {
        N(0, -1), NE(1, -1), E(1, 0), SE(1, 1), S(0, 1), SW(-1, 1), W(-1, 0), NW(-1, -1);

        final int x;
        final int z;

        Direction(int x, int z) {
            this.x = x;
            this.z = z;
        }
    }

    private ChunkDumper() {
    }

    static Path dump(Minecraft client, DumpFiles files) throws IOException {
        ClientChunkCache cache = client.level.getChunkSource();
        int chunkX = client.player.chunkPosition().x();
        int chunkZ = client.player.chunkPosition().z();
        // The storage is centred on the server's view centre, which can trail the player by a chunk or two.
        ChunkMap map = new ChunkMap(cache.storage.chunkRadius + 2);
        for (int dx = -map.radius(); dx <= map.radius(); dx++) {
            for (int dz = -map.radius(); dz <= map.radius(); dz++) {
                LevelChunk chunk = cache.getChunk(chunkX + dx, chunkZ + dz, ChunkStatus.FULL, false);
                if (chunk != null) {
                    map.setLoaded(dx, dz, hasBlocks(chunk));
                }
            }
        }

        StringBuilder out = new StringBuilder(DumpHeader.capture(client).comments());
        out.append("\n== Distances ==\n");
        out.append("client render distance option : ").append(client.options.renderDistance().get()).append(" chunks\n");
        out.append("server view distance (packet) : ").append(client.player.connection.serverChunkRadius).append(" chunks\n");
        out.append("effective render distance     : ").append(client.options.getEffectiveRenderDistance()).append(" chunks\n");
        out.append("server simulation distance    : ").append(client.level.getServerSimulationDistance()).append(" chunks\n");
        out.append("client cache storage radius   : ").append(cache.storage.chunkRadius).append(" chunks (max(2, view) + 3)\n");
        out.append("loaded chunks in the cache    : ").append(cache.getLoadedChunksCount()).append('\n');

        out.append("\n== Farthest loaded chunk by direction ==\n");
        out.append("blocks = from the player to the far edge (N/E/S/W) or far corner (diagonals) of that chunk\n");
        out.append("dir   farthest   blocks    without gaps   blocks\n");
        for (Direction dir : Direction.values()) {
            int far = map.farthest(dir.x, dir.z);
            int solid = map.farthestContiguous(dir.x, dir.z);
            out.append(TextUtil.fmt("%-3s   %8d   %6.1f    %12d   %6.1f%n", dir, far, blocks(client, dir, far), solid,
                    blocks(client, dir, solid)));
        }

        int outer = map.outermostRing();
        out.append("\n== Loaded chunks by ring (square rings; servers send a rounded area, so outer rings are partial) ==\n");
        out.append("ring   loaded   with blocks   total\n");
        for (int r = 0; r <= outer; r++) {
            ChunkMap.Ring ring = map.ring(r);
            out.append(TextUtil.fmt("%4d   %6d   %11d   %5d%n", r, ring.loaded(), ring.withBlocks(), ring.total()));
        }
        out.append("\n== Map (north up; # has blocks, o loaded but all air, . not loaded, P player) ==\n");
        out.append(map.ascii(Math.min(outer + 1, map.radius())));
        return files.write("chunks.txt", out.toString());
    }

    private static boolean hasBlocks(LevelChunk chunk) {
        for (LevelChunkSection section : chunk.getSections()) {
            if (!section.hasOnlyAir()) {
                return true;
            }
        }
        return false;
    }

    private static double blocks(Minecraft client, Direction dir, int chunks) {
        return chunks < 0 ? 0 : Math.hypot(axis(client.player.getX(), dir.x, chunks), axis(client.player.getZ(), dir.z, chunks));
    }

    private static double axis(double position, int step, int chunks) {
        int chunk = Math.floorDiv((int) Math.floor(position), 16) + step * chunks;
        return switch (step) {
            case 1 -> chunk * 16 + 16 - position;
            case -1 -> position - chunk * 16;
            default -> 0;
        };
    }
}
