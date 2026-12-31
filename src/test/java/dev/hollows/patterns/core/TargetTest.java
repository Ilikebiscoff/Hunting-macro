package dev.hollows.patterns.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Several structures for one boss. */
class TargetTest {
    private static final TargetDef BOSS = new TargetDef("Corleone", 0xFF5555, true, "Mithril");

    private static PatternDef structure(String name, String... blocks) {
        return new PatternDef(name, "", 1, true, List.of(new BlockGroup(List.of(blocks), 1, true)), 0, List.of(), 1, 0, 50, 0, 200, "")
                .withTarget(BOSS.name(), BOSS.color(), BOSS.area());
    }

    private static Match match(PatternDef pattern, int x, int blocks) {
        return new Match(pattern, new Box(x, 0, 0, x + 9, 9, 9), blocks, Map.of());
    }

    @Test
    void anEmptyStructureNeverMatches() {
        PatternDef empty = new PatternDef("Hideout", "", 1, true, List.of(new BlockGroup(List.of(), 1, true)), 0, List.of(), 1, 0, 50, 0, 200, "");
        assertFalse(empty.isComplete());
        assertEquals(0, PatternScan.run(empty, new Cells().fill(0, 60, 0, 9, 70, 9, "stone").build(), () -> false).matches().size());
    }

    @Test
    void onePlaceFoundByTwoStructuresIsOneWaypoint() {
        PatternDef hideout = structure("Hideout", "minecraft:clay");
        PatternDef lakefront = structure("Lakefront", "minecraft:sand");
        PatternDef other = PatternDef.blank("Other");
        MarkerBook book = new MarkerBook(() -> 5);
        book.offer(match(hideout, 0, 10), 20);
        book.offer(match(lakefront, 5, 20), 20);
        book.offer(match(other, 5, 99), 20);
        // Next to each other is not the same place.
        book.offer(match(hideout, 15, 10), 20);
        Set<String> all = Set.of(hideout.fullName(), lakefront.fullName(), "Other");
        assertEquals(List.of("Corleone - Lakefront", "Other", "Corleone - Hideout"), book.of(all).stream().map(Marker::pattern).toList());
        assertEquals("Corleone - Lakefront", book.of(all).getFirst().label());
        assertEquals(List.of("Corleone - Hideout", "Corleone - Hideout"), book.of(Set.of(hideout.fullName())).stream().map(Marker::pattern).toList(),
                "with the other one off, its own finds show");
        book.remove(book.of(all).getFirst());
        assertEquals(1, book.of(Set.of(hideout.fullName())).size(), "deleting a waypoint deletes the place");
        assertEquals(MarkerBook.Outcome.REMOVED_BY_PLAYER, book.offer(match(hideout, 1, 50), 20));
    }

    @Test
    void piecesJoinWhenTheMiddleBecomesVisible() {
        PatternDef hideout = structure("Hideout", "minecraft:clay");
        MarkerBook book = new MarkerBook(() -> 5);
        book.offer(match(hideout, 0, 10), 20);
        book.offer(match(hideout, 20, 10), 20);
        assertEquals(2, book.all().size());
        book.offer(new Match(hideout, new Box(0, 0, 0, 29, 9, 9), 30, Map.of()), 20);
        assertEquals(1, book.all().size());
    }

    @Test
    void theTargetGivesLookAndAreaToItsStructures() {
        String json = PatternJson.write(Settings.DEFAULT, List.of(BOSS), List.of(structure("Hideout", "minecraft:clay")))
                .replace("\"Mithril\"", "\"Lake\"").replace("Corleone - Hideout", "stale");
        PatternJson.Loaded loaded = PatternJson.read(json);
        assertEquals(List.of(), loaded.problems());
        assertTrue(loaded.hasTargets());
        assertEquals("Corleone - Hideout", loaded.patterns().getFirst().label());
        assertEquals("Lake", loaded.patterns().getFirst().area());
        PatternJson.Loaded bad = PatternJson.read("{\"version\":1,\"targets\":[3,{},{\"name\":\"A\"},{\"name\":\"a\"}],\"patterns\":["
                + "{\"name\":\"s\",\"target\":\"lost\",\"area\":\"Jungle\",\"groups\":[{\"blocks\":[\"clay\"]}]},{\"name\":\"S\",\"groups\":[{\"blocks\":[\"clay\"]}]}]}");
        assertEquals(List.of("A", "lost"), bad.targets().stream().map(TargetDef::name).toList());
        assertEquals("Jungle", bad.targets().getLast().area());
        assertEquals(2, bad.patterns().size(), "the same name in different targets is fine");
    }

    @Test
    void oldFilesAreKeptAndOnlyUntouchedGuessesGo() {
        PatternDef guardian = StarterPatterns.old().getFirst();
        PatternDef edited = StarterPatterns.old().getLast().withEnabled(true);
        PatternDef own = PatternDef.blank("Mine");
        List<PatternDef> migrated = StarterPatterns.migrate(List.of(guardian, edited, own));
        assertEquals(List.of(edited, own), migrated.subList(4, migrated.size()));
        assertEquals(StarterPatterns.all(), migrated.subList(0, 4));
        assertFalse(PatternJson.read("{\"version\":1,\"patterns\":[]}").hasTargets());
    }

    @Test
    void sharesCarryTargetsAndOldCodesStillLoad() {
        Set<String> known = Set.of("minecraft:clay", "minecraft:granite", "minecraft:vine");
        ShareBundle bundle = new ShareBundle(List.of(structure("Hideout", "minecraft:clay")), List.of(), Optional.empty(), List.of(BOSS, StarterPatterns.KEY_GUARDIAN));
        assertEquals(List.of(BOSS), bundle.targets(), "only what is used");
        ShareCodec.Decoded decoded = ShareCodec.readCode(ShareCodec.toCode(bundle), known);
        assertEquals(List.of(), decoded.problems());
        assertEquals(Optional.of(bundle), decoded.bundle());
    }

    /** Files that the released 1.3.0 wrote in a real game. */
    private static String released(String name) throws IOException {
        try (InputStream in = TargetTest.class.getResourceAsStream("/from-1.3.0/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void codesAndFilesOfTheReleasedVersionStillLoad() throws IOException {
        Set<String> known = new HashSet<>();
        PatternJson.Loaded config = PatternJson.read(released("patterns.json"));
        assertEquals(List.of(), config.problems());
        assertFalse(config.hasTargets());
        assertEquals(5, config.patterns().size());
        config.patterns().forEach(pattern -> known.addAll(pattern.allBlocks()));
        List<PatternDef> migrated = StarterPatterns.migrate(config.patterns());
        assertEquals(config.patterns().subList(2, 5), migrated.subList(4, 7), "own patterns stay as they are");
        assertEquals(7, migrated.size());

        for (ShareCodec.Decoded decoded : List.of(ShareCodec.readCode(released("code.txt"), known),
                ShareCodec.readFile(released("shared.hpat.json").getBytes(StandardCharsets.UTF_8), known))) {
            ShareBundle bundle = decoded.bundle().orElseThrow();
            assertTrue(bundle.patterns().size() >= 3);
            assertEquals(List.of(), bundle.targets());
            assertTrue(bundle.patterns().stream().allMatch(pattern -> pattern.target().isEmpty() && pattern.isComplete()));
        }
        assertEquals(List.of(1, 2, 1), migrated.stream().filter(pattern -> pattern.name().equals("Succession 1")).findFirst().orElseThrow().sequence());
        assertTrue(new MarkerBook(() -> 5).load(released("waypoints.json")));
    }

    @Test
    void renamingIsPerTarget() {
        PatternDef hideout = structure("Hideout", "minecraft:clay");
        List<PatternDef> added = ShareMerge.renamed(List.of(hideout, PatternDef.blank("Hideout")), List.of(hideout));
        assertEquals(List.of("Corleone - Hideout (2)", "Hideout"), added.stream().map(PatternDef::fullName).toList());
        assertEquals("Corleone - Hideout (2)", added.getFirst().label());
        PatternForm form = new PatternForm(hideout);
        assertFalse(form.check(Set.of("minecraft:clay"), List.of("corleone - hideout")).problems().isEmpty());
        assertTrue(form.check(Set.of("minecraft:clay"), List.of("Hideout")).problems().isEmpty());
    }
}
