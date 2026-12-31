package dev.hollows.patterns.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hollows.patterns.core.BlockLibrary.Order;
import dev.hollows.patterns.core.BlockLibrary.Source;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class BlockLibraryTest {
    private static final PatternDef GUARDIAN = StarterPatterns.old().getFirst();
    private long now = 1000;
    private final BlockLibrary library = new BlockLibrary(() -> now);

    private static Match match(int blocks) {
        return new Match(GUARDIAN, new Box(0, 100, 0, 9, 110, 9), blocks, Map.of("minecraft:granite", blocks - 5, "minecraft:vine", 5));
    }

    @Test
    void repeatedIdentificationCountsInOneEntry() {
        library.identify(List.of("minecraft:granite"), Source.LOOKING_AT, "A", "Jungle");
        now = 2000;
        library.identify(List.of("minecraft:granite", "minecraft:vine"), Source.AROUND_ME, "B", "Jungle");
        now = 3000;
        library.identify(List.of("minecraft:granite"), Source.AROUND_ME, "", "");
        List<BlockLibrary.Entry> entries = library.entries(Order.COUNT);
        assertEquals(2, entries.size());
        assertEquals(new BlockLibrary.Entry("minecraft:granite", 1000, 3000, 3, Map.of("looking-at", 1, "around-me", 2),
                List.of("A", "B"), List.of("Jungle")), entries.getFirst());
    }

    @Test
    void aMatchCountsOnceAndKeepsItsLargestSnapshot() {
        library.confirm(match(80), "Jungle", "m1A");
        library.confirm(match(120), "Jungle", "m1A");
        library.confirm(match(90), "Jungle", "m1A");
        assertEquals(List.of(1, 1), library.entries(Order.NAME).stream().map(BlockLibrary.Entry::count).toList());
        assertEquals(1, library.snapshots().size());
        BlockLibrary.Snapshot snapshot = library.snapshots().getFirst();
        assertEquals(120, snapshot.blocks());
        assertEquals("5 105 5", snapshot.center());
        assertEquals(115, snapshot.histogram().get("minecraft:granite"));
        library.confirm(match(80), "Jungle", "m2B");
        assertEquals(2, library.snapshots().size());
        assertEquals(2, library.entries(Order.NAME).getFirst().count());
    }

    @Test
    void sorting() {
        library.identify(List.of("minecraft:vine"), Source.TYPED, "", "");
        now = 2000;
        library.identify(List.of("minecraft:granite"), Source.TYPED, "", "");
        library.identify(List.of("minecraft:sand", "minecraft:sand"), Source.TYPED, "", "");
        assertEquals(List.of("sand", "granite", "vine"), names(Order.COUNT));
        assertEquals(List.of("granite", "sand", "vine"), names(Order.NAME));
        assertEquals("vine", names(Order.FIRST).getFirst());
        assertEquals("vine", names(Order.LATEST).getLast());
    }

    private List<String> names(Order order) {
        return library.entries(order).stream().map(entry -> BlockIds.shorten(entry.block())).toList();
    }

    @Test
    void survivesARestart(@TempDir Path directory) throws IOException {
        Path file = directory.resolve("sub/identified-blocks.json");
        library.confirm(match(80), "Jungle", null);
        library.identify(List.of("minecraft:sand"), Source.TYPED, "A", "Jungle");
        SafeFile.write(file, library.takeUnsaved().orElseThrow());
        SafeFile.write(file, SafeFile.read(file).orElseThrow());
        try (Stream<Path> files = Files.list(file.getParent())) {
            assertEquals(List.of(file), files.toList(), "no temporary file is left");
        }
        assertTrue(library.takeUnsaved().isEmpty(), "nothing changed since the save");

        BlockLibrary restarted = new BlockLibrary(() -> now);
        String json = SafeFile.read(file).orElseThrow();
        assertTrue(json.contains("\"version\": 1"));
        assertEquals(List.of(), restarted.load(json));
        assertEquals(library.entries(Order.NAME), restarted.entries(Order.NAME));
        assertEquals(library.snapshots(), restarted.snapshots());
        assertTrue(SafeFile.read(directory.resolve("missing.json")).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "null", "[]", "3", "{", "{}", "{\"blocks\":{},\"matches\":1}", "\u0000"})
    void corruptFileGivesAnEmptyLibrary(String json) {
        assertFalse(library.load(json).isEmpty());
        assertEquals(List.of(), library.entries(Order.NAME));
        library.identify(List.of("minecraft:sand"), Source.TYPED, "", "");
        assertEquals(1, library.entries(Order.NAME).size());
    }

    @Test
    void corruptEntriesAreDroppedAndGoodOnesKept() {
        String good = "{\"block\":\"minecraft:sand\",\"firstSeen\":1,\"lastSeen\":2,\"count\":3,\"sources\":{\"typed\":3},\"patterns\":[],\"areas\":[]}";
        List<String> problems = library.load("{\"version\":1,\"blocks\":[" + good + "," + good
                + ",null,5,{},{\"block\":\"minecraft:x\",\"count\":\"many\"},{\"block\":\"Bad Id\",\"count\":1,\"sources\":{},\"patterns\":[],\"areas\":[]}],"
                + "\"matches\":[{\"pattern\":\"x\"},7]}");
        assertEquals(1, library.entries(Order.NAME).size());
        assertEquals(3, library.entries(Order.NAME).getFirst().count());
        assertEquals(0, library.snapshots().size());
        assertTrue(problems.size() >= 6, problems.toString());
        library.export();
    }

    @Test
    void deleteClearAndExport() {
        library.confirm(match(80), "Jungle", "m1A");
        String text = library.export();
        assertTrue(text.contains("minecraft:granite  x1") && text.contains("match x1") && text.contains("lobby : m1A")
                && text.contains("blocks: 80 (granite x75, vine x5)"), text);
        library.delete("minecraft:granite");
        assertEquals(List.of("vine"), names(Order.NAME));
        library.clear();
        assertEquals(List.of(), names(Order.NAME));
        assertEquals(List.of(), library.snapshots());
    }
}
