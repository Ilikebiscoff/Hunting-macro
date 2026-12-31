package dev.hollows.patterns;

import dev.hollows.patterns.core.ColumnDef;
import dev.hollows.patterns.core.ColumnScan;
import dev.hollows.patterns.core.PatternDef;
import dev.hollows.patterns.core.SectionCells;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/**
 * Copies of the chunk sections that contain blocks of interest. Chunks are queued and read a few sections per tick on
 * the client thread, because chunk data may change there at any time. The copies are immutable, so a worker thread can
 * search a {@link #snapshot()}.
 */
final class SectionIndex {
    private final Map<Block, String> wanted;
    private final int minSectionY;
    private final int maxSectionY;
    private final Map<Long, SectionCells> sections = new HashMap<>();
    private final Set<Long> queue = new LinkedHashSet<>();
    private final Set<Long> scanned = new HashSet<>();
    /** Columns stand in a single chunk, so they are compared right there and nothing is copied. */
    private final Set<ColumnKey> columns = new HashSet<>();
    private final Map<Long, Map<ColumnKey, ColumnScan.Found>> found = new HashMap<>();
    private final Map<BlockState, String> stateTexts = new IdentityHashMap<>();
    /** For the chunk at the head of the queue. */
    private Map<ColumnKey, ColumnScan.Finder> finders = Map.of();
    /** What makes two patterns look for the same column. */
    private record ColumnKey(ColumnDef column, int minY, int maxY) {
        static ColumnKey of(PatternDef pattern) {
            return new ColumnKey(pattern.column().withNote(""), pattern.minY(), pattern.maxY());
        }
    }

    /** Next section of the chunk at the head of the queue. */
    private int cursor;
    private boolean changed;

    SectionIndex(Collection<PatternDef> patterns) {
        Set<String> ids = new HashSet<>();
        patterns.stream().filter(pattern -> !pattern.isColumn()).forEach(pattern -> ids.addAll(pattern.allBlocks()));
        patterns.stream().filter(PatternDef::isColumn).filter(PatternDef::isComplete).forEach(pattern -> columns.add(ColumnKey.of(pattern)));
        wanted = Blocks.resolve(ids);
        minSectionY = patterns.stream().mapToInt(PatternDef::minY).min().orElse(0) >> 4;
        maxSectionY = patterns.stream().mapToInt(PatternDef::maxY).max().orElse(0) >> 4;
    }

    /** True if both read the same blocks from the same heights. */
    boolean covers(SectionIndex other) {
        return wanted.keySet().equals(other.wanted.keySet()) && columns.equals(other.columns) && minSectionY == other.minSectionY && maxSectionY == other.maxSectionY;
    }

    void enqueue(ChunkPos pos) {
        queue.add(pos.pack());
    }

    /**
     * Queues the loaded chunks in range, nearest first: those not read yet, and those at most {@code nearChunks} away.
     */
    void enqueueLoaded(ClientLevel level, LocalPlayer player, int distance, int viewChunks, int nearChunks) {
        ChunkPos center = player.chunkPosition();
        int radius = Math.min(distance / 16 + 1, viewChunks);
        List<ChunkPos> found = new ArrayList<>();
        for (int x = center.x() - radius; x <= center.x() + radius; x++) {
            for (int z = center.z() - radius; z <= center.z() + radius; z++) {
                ChunkPos pos = new ChunkPos(x, z);
                if ((pos.getChessboardDistance(center) <= nearChunks || !scanned.contains(pos.pack())) && chunk(level, pos.pack()) != null) {
                    found.add(pos);
                }
            }
        }
        found.sort((a, b) -> Integer.compare(a.distanceSquared(center), b.distanceSquared(center)));
        found.forEach(this::enqueue);
    }

    void unload(ChunkPos pos) {
        if (queue.remove(pos.pack())) {
            // It may have been the half-read one at the head.
            cursor = 0;
        }
        scanned.remove(pos.pack());
        found.remove(pos.pack());
        for (int y = minSectionY; y <= maxSectionY; y++) {
            sections.remove(SectionCells.key(pos.x(), y, pos.z()));
        }
    }

    /**
     * Works on the queue until it is empty or a limit is reached.
     *
     * @param maxCopies sections to copy; a section whose palette holds nothing of interest costs almost nothing
     */
    void step(ClientLevel level, LocalPlayer player, int distance, int maxCopies, long maxNanos) {
        long deadline = System.nanoTime() + maxNanos;
        int copies = 0;
        while (!queue.isEmpty()) {
            Iterator<Long> head = queue.iterator();
            long key = head.next();
            LevelChunk chunk = chunk(level, key);
            if (chunk != null && isNear(player, chunk.getPos(), distance)) {
                LevelChunkSection[] all = chunk.getSections();
                if (cursor == 0) {
                    finders = new HashMap<>();
                    columns.forEach(column -> finders.put(column, new ColumnScan.Finder(column.column(), column.minY(), column.maxY())));
                }
                for (; cursor < all.length; cursor++) {
                    if (copies >= maxCopies || System.nanoTime() > deadline) {
                        return;
                    }
                    int sectionY = chunk.getMinSectionY() + cursor;
                    if (sectionY >= minSectionY && sectionY <= maxSectionY) {
                        copies += read(all[cursor], chunk.getPos().x(), sectionY, chunk.getPos().z());
                        copies += readColumns(chunk, all[cursor], sectionY);
                    }
                }
                scanned.add(key);
                keepColumns(key);
            }
            cursor = 0;
            head.remove();
        }
    }

    /** Compares the columns that have their rarest step in this section. @return the work done, counted in copies */
    private int readColumns(LevelChunk chunk, LevelChunkSection section, int sectionY) {
        int work = 0;
        for (Map.Entry<ColumnKey, ColumnScan.Finder> entry : finders.entrySet()) {
            ColumnDef column = entry.getKey().column();
            ColumnDef.Step anchor = column.steps().get(column.anchor());
            if (section.hasOnlyAir() || !section.maybeHas(state -> anchor.fits(text(state)))) {
                continue;
            }
            work++;
            Map<BlockState, Boolean> fits = new IdentityHashMap<>();
            for (int i = 0; i < SectionCells.SIZE; i++) {
                if (fits.computeIfAbsent(section.getBlockState(i & 15, i >> 8, i >> 4 & 15), state -> anchor.fits(text(state)))) {
                    int x = chunk.getPos().getMinBlockX() + (i & 15);
                    int z = chunk.getPos().getMinBlockZ() + (i >> 4 & 15);
                    entry.getValue().check(x, sectionY * 16 + (i >> 8), z,
                            y -> chunk.isOutsideBuildHeight(y) ? "" : text(chunk.getBlockState(new BlockPos(x, y, z))));
                }
            }
        }
        return work;
    }

    private String text(BlockState state) {
        return stateTexts.computeIfAbsent(state, BlockStateParser::serialize);
    }

    private void keepColumns(long key) {
        Map<ColumnKey, ColumnScan.Found> fresh = new HashMap<>();
        finders.forEach((column, finder) -> fresh.put(column, finder.take()));
        fresh.values().removeIf(ColumnScan.Found.NOTHING::equals);
        Map<ColumnKey, ColumnScan.Found> old = fresh.isEmpty() ? found.remove(key) : found.put(key, fresh);
        changed |= !fresh.equals(old == null ? Map.of() : old);
    }

    /** What the chunks read so far gave for a pattern that looks for a column. */
    List<ColumnScan.Found> columns(PatternDef pattern) {
        ColumnKey key = ColumnKey.of(pattern);
        return found.values().stream().map(chunk -> chunk.get(key)).filter(Objects::nonNull).toList();
    }

    /** @return how many sections were copied, 0 or 1 */
    private int read(LevelChunkSection section, int x, int y, int z) {
        long key = SectionCells.key(x, y, z);
        if (section.hasOnlyAir() || !section.maybeHas(state -> wanted.containsKey(state.getBlock()))) {
            changed |= sections.remove(key) != null;
            return 0;
        }
        byte[] codes = new byte[SectionCells.SIZE];
        Map<Block, Integer> palette = new HashMap<>();
        List<String> names = new ArrayList<>();
        for (int i = 0; i < SectionCells.SIZE; i++) {
            Block block = section.getBlockState(i & 15, i >> 8, i >> 4 & 15).getBlock();
            String id = wanted.get(block);
            if (id == null) {
                continue;
            }
            Integer code = palette.get(block);
            if (code == null) {
                if (names.size() == SectionCells.MAX_PALETTE) {
                    continue;
                }
                names.add(id);
                code = names.size();
                palette.put(block, code);
            }
            codes[i] = code.byteValue();
        }
        SectionCells cells = new SectionCells(x, y, z, codes, names.toArray(String[]::new));
        SectionCells old = names.isEmpty() ? sections.remove(key) : sections.put(key, cells);
        changed |= names.isEmpty() ? old != null : !cells.sameContent(old);
        return 1;
    }

    boolean isIdle() {
        return queue.isEmpty();
    }

    int scannedChunks() {
        return scanned.size();
    }

    /** True once after the copies changed. */
    boolean takeChanged() {
        boolean result = changed;
        changed = false;
        return result;
    }

    List<SectionCells> snapshot() {
        return List.copyOf(sections.values());
    }

    private static LevelChunk chunk(ClientLevel level, long key) {
        return level.getChunkSource().getChunk(ChunkPos.getX(key), ChunkPos.getZ(key), ChunkStatus.FULL, false);
    }

    private static boolean isNear(LocalPlayer player, ChunkPos pos, int distance) {
        double dx = Math.max(0, Math.max(pos.getMinBlockX() - player.getX(), player.getX() - pos.getMaxBlockX() - 1));
        double dz = Math.max(0, Math.max(pos.getMinBlockZ() - player.getZ(), player.getZ() - pos.getMaxBlockZ() - 1));
        return dx * dx + dz * dz <= (double) distance * distance;
    }
}
