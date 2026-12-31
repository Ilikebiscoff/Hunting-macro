package dev.hollows.patterns.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.zip.GZIPOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ShareCodecTest {
    private static final PatternDef ORDERED = new PatternDef("My \u00E9 tower", "Tower", 0x12AB34, true,
            List.of(new BlockGroup(List.of("minecraft:granite", "minecraft:vine"), 3, true), new BlockGroup(List.of("minecraft:clay"), 2, true)),
            2, List.of("minecraft:water"), 5, 900, 33, -10, 99, "Jungle, Mithril", List.of(1, 2, 1));
    private static final Set<String> KNOWN = known();
    private static final ShareBundle FULL = new ShareBundle(List.of(StarterPatterns.old().getFirst(), StarterPatterns.old().getLast(), ORDERED),
            List.of(new SharedBlock("minecraft:granite", 7, List.of("My \u00E9 tower"), List.of("Jungle"))),
            Optional.of(Settings.DEFAULT.withDistance(650).withThroughWalls(false)));

    private static Set<String> known() {
        Set<String> ids = new HashSet<>(ORDERED.allBlocks());
        StarterPatterns.old().forEach(pattern -> ids.addAll(pattern.allBlocks()));
        return Set.copyOf(ids);
    }

    private static String code(String json) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream zip = new GZIPOutputStream(bytes)) {
            zip.write(json.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new AssertionError(e);
        }
        return "HPAT1:" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.toByteArray());
    }

    private static ShareCodec.Decoded file(String json) {
        return ShareCodec.readFile(json.getBytes(StandardCharsets.UTF_8), KNOWN);
    }

    private static String pattern(String name, String blocks) {
        return "{\"name\":" + name + ",\"groups\":[{\"blocks\":[" + blocks + "],\"minCount\":5}]}";
    }

    private static ShareCodec.Decoded patterns(String list) {
        return file("{\"version\":1,\"patterns\":[" + list + "]}");
    }

    private static void assertRefused(ShareCodec.Decoded decoded, String reason) {
        assertTrue(decoded.bundle().isEmpty());
        assertTrue(decoded.error().contains(reason), decoded.error());
    }

    @Test
    void codeAndFileComeBackTheSame() {
        String code = ShareCodec.toCode(FULL);
        assertTrue(code.matches("HPAT1:[A-Za-z0-9_-]+"), code);
        for (ShareCodec.Decoded decoded : List.of(ShareCodec.readCode(code, KNOWN), file(ShareCodec.toJson(FULL)), file(code + "\n"))) {
            assertEquals(List.of(), decoded.problems());
            assertEquals(Optional.of(FULL), decoded.bundle());
        }
        // The bundle switches patterns off itself, so compare with the originals too.
        assertEquals(ORDERED.withEnabled(false), ShareCodec.readCode(code, KNOWN).bundle().orElseThrow().patterns().getLast());
    }

    @Test
    void onlyTheChosenPartsAreInIt() {
        ShareBundle blocksOnly = new ShareBundle(List.of(), FULL.blocks(), Optional.empty());
        assertFalse(ShareCodec.toJson(blocksOnly).contains("patterns\": [\n    {"));
        assertFalse(ShareCodec.toJson(blocksOnly).contains("settings"));
        assertEquals(Optional.of(blocksOnly), ShareCodec.readCode(ShareCodec.toCode(blocksOnly), KNOWN).bundle());
        assertTrue(ShareCodec.refusal(new ShareBundle(List.of(), List.of(), Optional.empty())).isPresent());
        assertTrue(ShareCodec.refusal(FULL).isEmpty());
    }

    @Test
    void discordFormattingAroundACodeDoesNotMatter() {
        String code = ShareCodec.toCode(FULL);
        String wrapped = " ```\n" + code.substring(0, 50) + "\r\n" + code.substring(50) + "\n``` ";
        assertEquals(Optional.of(FULL), ShareCodec.readCode(wrapped, KNOWN).bundle());
    }

    @Test
    void patternsAreSwitchedOffWhateverTheInputSays() {
        String json = "{\"version\":1,\"patterns\":[" + pattern("\"A\"", "\"granite\"").replaceFirst("\\{", "{\"enabled\":true,") + "],"
                + "\"settings\":{\"enabled\":true}}";
        ShareBundle bundle = file(json).bundle().orElseThrow();
        assertFalse(bundle.patterns().getFirst().enabled());
        assertFalse(ShareCodec.toJson(new ShareBundle(List.of(ORDERED), List.of(), FULL.settings())).contains("enabled"));
    }

    @Test
    void theModsOwnFilesCanBeImportedAsTheyAre() {
        ShareBundle bundle = file(PatternJson.write(Settings.DEFAULT, List.of(), List.of(ORDERED))).bundle().orElseThrow();
        assertEquals(List.of(ORDERED.withEnabled(false)), bundle.patterns());
        BlockLibrary library = new BlockLibrary(() -> 5);
        library.identify(List.of("minecraft:vine"), BlockLibrary.Source.TYPED, "P", "Jungle");
        assertEquals(List.of(new SharedBlock("minecraft:vine", 1, List.of("P"), List.of("Jungle"))),
                file(library.takeUnsaved().orElseThrow()).bundle().orElseThrow().blocks());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "hello", "HPAT:", "HPAT1", "HPAT1:", "HPAT1:!!!", "HPAT1:AAAA", "HPAT99999999999:AAAA", "HPAT1:\u00A7\u0000", "https://example.com"})
    void garbageIsRefusedWithoutAnException(String text) {
        ShareCodec.Decoded decoded = ShareCodec.readCode(text, KNOWN);
        assertTrue(decoded.bundle().isEmpty());
        assertFalse(decoded.error().isBlank());
    }

    @Test
    void damagedCodesNeverThrowAndCutOnesAreRefused() {
        String code = ShareCodec.toCode(FULL);
        for (int length = 0; length < code.length() - 12; length += 7) {
            assertTrue(ShareCodec.readCode(code.substring(0, length), KNOWN).bundle().isEmpty(), "cut at " + length);
        }
        Random random = new Random(1);
        for (int i = 0; i < 2000; i++) {
            char[] changed = code.toCharArray();
            changed[6 + random.nextInt(changed.length - 6)] = (char) (33 + random.nextInt(90));
            ShareCodec.readCode(new String(changed), KNOWN);
        }
        String json = ShareCodec.toJson(FULL);
        for (int i = 0; i < 2000; i++) {
            char[] changed = json.toCharArray();
            for (int n = 0; n < 3; n++) {
                changed[random.nextInt(changed.length)] = "{}[]\",:0-9etrue\u00A7\u0000".charAt(random.nextInt(17));
            }
            file(new String(changed));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "[]", "3", "{", "{}", "{\"version\":null}", "{\"version\":\"1\"}", "{\"version\":1}",
            "{\"version\":1,\"format\":\"other\",\"patterns\":[]}", "{\"version\":1,\"patterns\":{},\"blocks\":7}",
            "{\"version\":1,\"patterns\":[null,1,{},{\"name\":\"x\"},{\"name\":[],\"groups\":[null]}],\"blocks\":[null,{},{\"block\":[]},{\"block\":true}]}"})
    void badJsonIsRefused(String json) {
        assertTrue(file(json).bundle().isEmpty());
        assertTrue(ShareCodec.readCode(code(json), KNOWN).bundle().isEmpty());
    }

    @Test
    void otherVersionsAreRefusedAndNotCalledDamaged() {
        for (ShareCodec.Decoded decoded : List.of(ShareCodec.readCode("HPAT2:whatever", KNOWN), file("{\"version\":2,\"patterns\":[]}"),
                ShareCodec.readCode(code("{\"version\":2}"), KNOWN))) {
            assertRefused(decoded, "share format 2, but this mod reads format 1");
            assertFalse(decoded.damaged());
        }
    }

    @Test
    void oversizedInputIsRefused() {
        assertRefused(ShareCodec.readCode("HPAT1:" + "A".repeat(ShareCodec.MAX_CODE), KNOWN), "Too long");
        assertRefused(ShareCodec.readFile(new byte[ShareCodec.MAX_JSON_BYTES + 1], KNOWN), "Too large");
    }

    @Test
    void zipBombIsStoppedEarly() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream zip = new GZIPOutputStream(bytes)) {
            byte[] spaces = " ".repeat(1 << 20).getBytes(StandardCharsets.UTF_8);
            for (int i = 0; i < 280; i++) {
                zip.write(spaces);
            }
        }
        String bomb = "HPAT1:" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.toByteArray());
        assertTrue(bomb.length() < ShareCodec.MAX_CODE, "it passes the length check: " + bomb.length());
        assertTimeoutPreemptively(Duration.ofSeconds(2), () -> assertRefused(ShareCodec.readCode(bomb, KNOWN), "Too large"));
    }

    @Test
    void hostileJsonIsHandledQuickly() {
        String deep = "[".repeat(1_000_000);
        String manyIds = IntStream.range(0, 180_000).mapToObj(i -> "\"b" + i + "\"").collect(Collectors.joining(","));
        String longName = "\"" + "n".repeat(1_000_000) + "\"";
        String zeros = "0,".repeat(400_000) + "0";
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            assertRefused(file(deep), "damaged");
            assertTrue(patterns(pattern("\"A\"", manyIds)).problems().stream().anyMatch(p -> p.contains("kept the first " + ShareCodec.MAX_IDS)));
            ShareCodec.Decoded decoded = patterns(pattern(longName, zeros));
            assertEquals(ShareCodec.MAX_NAME, decoded.bundle().orElseThrow().patterns().getFirst().name().length());
            assertTrue(decoded.problems().size() <= ShareCodec.MAX_PROBLEMS + 1, "problems are limited");
            assertTrue(decoded.problems().stream().allMatch(problem -> problem.length() <= 200));
        });
    }

    @Test
    void tooManyPatternsGroupsAndBlocksAreCutAndReported() {
        ShareCodec.Decoded many = patterns(IntStream.range(0, 250).mapToObj(i -> pattern("\"P" + i + "\"", "\"vine\"")).collect(Collectors.joining(",")));
        assertEquals(ShareCodec.MAX_PATTERNS, many.bundle().orElseThrow().patterns().size());
        assertTrue(many.problems().getFirst().contains("250 entries, kept the first 200"));
        ShareCodec.Decoded groups = patterns("{\"name\":\"A\",\"groups\":[" + Stream.generate(() -> "{\"blocks\":[\"vine\"]}").limit(40)
                .collect(Collectors.joining(",")) + "]}");
        assertEquals(PatternDef.MAX_GROUPS, groups.bundle().orElseThrow().patterns().getFirst().groups().size());
        assertTrue(groups.problems().getFirst().contains("40 entries"));
        ShareBundle tooMany = new ShareBundle(IntStream.range(0, 201).mapToObj(i -> PatternDef.blank("P" + i)).toList(), List.of(), Optional.empty());
        assertTrue(ShareCodec.refusal(tooMany).orElseThrow().contains("200 patterns"));
    }

    @Test
    void unknownBlocksAreDroppedAndReported() {
        ShareCodec.Decoded decoded = file("{\"version\":1,\"patterns\":[" + pattern("\"A\"", "\"granite\",\"moon_rock\",\"mod:thing\"") + ","
                + pattern("\"B\"", "\"moon_rock\"") + "],\"blocks\":[{\"block\":\"minecraft:moon_rock\",\"count\":2},{\"block\":\"vine\",\"count\":-4}]}");
        ShareBundle bundle = decoded.bundle().orElseThrow();
        assertEquals(List.of("minecraft:granite"), bundle.patterns().getFirst().allBlocks());
        assertFalse(bundle.patterns().getLast().isComplete());
        assertEquals(List.of(new SharedBlock("minecraft:vine", 1, List.of(), List.of())), bundle.blocks());
        String problems = String.join("\n", decoded.problems());
        assertTrue(problems.contains("\"A\": dropped 2 unknown blocks: moon_rock, mod:thing"), problems);
        assertTrue(problems.contains("\"B\": a group has no blocks left"), problems);
        assertTrue(problems.contains("unknown identified block minecraft:moon_rock"), problems);
    }

    @Test
    void namesAreCleaned() {
        ShareCodec.Decoded decoded = patterns("{\"name\":\"\u00A7cRed\\u0000\\n\u202Ename\u200B \u00A7\",\"label\":\"\u00A7k\u00A7l\",\"area\":\"\u00A7bJungle\","
                + "\"groups\":[{\"blocks\":[\"vine\"]}]}," + pattern("\"\u00A7a\"", "\"vine\""));
        List<PatternDef> patterns = decoded.bundle().orElseThrow().patterns();
        assertEquals("Red name", patterns.getFirst().name());
        assertEquals("Red name", patterns.getFirst().label());
        assertEquals("Jungle", patterns.getFirst().area());
        assertEquals("Unnamed", patterns.getLast().name());
        assertFalse(decoded.problems().isEmpty());
        assertEquals("ab\uD83D\uDE00", ShareText.clean("ab\uD83D\uDE00cd", 4));
        assertEquals("ab", ShareText.clean("ab\uD83D\uDE00cd", 3));
        assertEquals("aa", ShareText.clean("\u00A7\u00A7aa", 9));
    }

    @Test
    void readableTextHasTheBlockListsAndCannotFormat() {
        PatternDef sneaky = ORDERED.withName("```@everyone");
        String text = ShareText.readable(new ShareBundle(List.of(StarterPatterns.old().getFirst(), sneaky), FULL.blocks(), FULL.settings()));
        assertTrue(text.contains("1. " + StarterPatterns.old().getFirst().name()), text);
        assertTrue(text.contains("at least 40: granite, granite_stairs"), text);
        assertTrue(text.contains("Must not: water") && text.contains("Order: 1, 2, 1") && text.contains("Area: Jungle"), text);
        assertTrue(text.startsWith("```\n") && text.endsWith("\n```"));
        assertFalse(text.substring(3, text.length() - 3).contains("`"));
    }

    @Test
    void mergeRenamesDuplicates() {
        PatternDef tower = PatternDef.blank("Tower").withEnabled(true);
        List<PatternDef> own = List.of(tower, PatternDef.blank("tower (2)"));
        List<PatternDef> added = ShareMerge.renamed(List.of(PatternDef.blank("TOWER").withEnabled(true), PatternDef.blank("Tower"), PatternDef.blank("Other")), own);
        assertEquals(List.of("TOWER (3)", "Tower (4)", "Other"), added.stream().map(PatternDef::name).toList());
        assertTrue(added.stream().noneMatch(PatternDef::enabled));
        // For a Replace there is nothing to collide with, except the share itself.
        assertEquals(List.of("Tower", "tower (2)"), ShareMerge.renamed(List.of(tower, PatternDef.blank("tower")), List.of()).stream().map(PatternDef::name).toList());
    }

    @Test
    void settingsDifferencesLeaveOutTheMasterSwitch() {
        assertEquals(List.of(), ShareMerge.settingsChanges(Settings.DEFAULT, Settings.DEFAULT.withEnabled(false)));
        assertEquals(List.of("Through walls: yours on, shared off", "Distance: yours 400, shared 650"),
                ShareMerge.settingsChanges(Settings.DEFAULT, FULL.settings().orElseThrow()));
    }

    @Test
    void sharedBlocksJoinTheLibraryOnce() {
        BlockLibrary library = new BlockLibrary(() -> 9);
        library.identify(List.of("minecraft:granite"), BlockLibrary.Source.TYPED, "Mine", "Jungle");
        List<SharedBlock> shared = List.of(new SharedBlock("minecraft:granite", 50, List.of("Theirs"), List.of("Mines")),
                new SharedBlock("minecraft:vine", 4, List.of(), List.of()));
        assertEquals(1, library.addShared(shared, false));
        assertEquals(0, library.addShared(shared, false));
        assertEquals(List.of(new BlockLibrary.Entry("minecraft:granite", 9, 9, 1, Map.of("typed", 1), List.of("Mine", "Theirs"), List.of("Jungle", "Mines")),
                new BlockLibrary.Entry("minecraft:vine", 9, 9, 4, Map.of("shared", 4), List.of(), List.of())), library.entries(BlockLibrary.Order.NAME));
        BlockLibrary reloaded = new BlockLibrary(() -> 9);
        assertEquals(List.of(), reloaded.load(library.takeUnsaved().orElseThrow()));
        assertEquals(library.entries(BlockLibrary.Order.NAME), reloaded.entries(BlockLibrary.Order.NAME));
        assertEquals(2, library.addShared(shared, true));
        assertEquals(50, library.entries(BlockLibrary.Order.COUNT).getFirst().count());
    }
}
