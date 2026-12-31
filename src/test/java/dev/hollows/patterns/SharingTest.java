package dev.hollows.patterns;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hollows.patterns.core.BlockLibrary;
import dev.hollows.patterns.core.PatternDef;
import dev.hollows.patterns.core.Settings;
import dev.hollows.patterns.core.ShareBundle;
import dev.hollowswaypoints.feature.Outcome;
import dev.hollows.patterns.core.ShareCodec;
import dev.hollows.patterns.core.SharedBlock;
import dev.hollows.patterns.core.StarterPatterns;
import dev.hollows.patterns.core.TargetDef;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Everything of the import and export that does not need the running game; the game test covers clipboard and block registry. */
class SharingTest {
    private static final PatternDef THEIRS = PatternDef.blank("Theirs").withEnabled(true);

    @TempDir
    private Path directory;

    /** Switched on patterns are looked up in the block registry. */
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private PatternController controller() {
        PatternController controller = new PatternController(directory);
        controller.load();
        return controller;
    }

    private List<String> sharedFiles() throws IOException {
        try (Stream<Path> files = Files.list(directory.resolve("shared"))) {
            return files.map(file -> file.getFileName().toString()).sorted().toList();
        }
    }

    @Test
    void filesGoIntoTheFolderWhateverTheNameSays() throws IOException {
        Sharing sharing = new Sharing(controller(), directory.resolve("shared"));
        for (String name : List.of("../../evil", "C:\\x", "my patterns.hpat.json", "", "same", "same")) {
            assertTrue(sharing.saveFile(sharing.everything(), name).good());
        }
        List<String> files = sharedFiles();
        assertEquals(6, files.size(), files.toString());
        assertTrue(files.stream().allMatch(file -> file.matches("(evil|C-x|my-patterns|patterns|same)-\\d{8}-\\d{6}(-\\d)?\\.hpat\\.json")), files.toString());
        assertEquals(6, sharing.files().size());
        Set<String> known = new HashSet<>();
        StarterPatterns.all().forEach(pattern -> known.addAll(pattern.allBlocks()));
        ShareCodec.Decoded decoded = ShareCodec.readFile(Files.readAllBytes(sharing.files().getFirst().path()), known);
        assertEquals(Optional.of(new ShareBundle(StarterPatterns.all(), List.of(), Optional.empty())), decoded.bundle());
        assertEquals("a".repeat(40), Sharing.fileName("a".repeat(500)));
    }

    @Test
    void otherFilesInTheFolderAreNotOffered() throws IOException {
        Path shared = Files.createDirectories(directory.resolve("shared"));
        for (String name : List.of("friend.json", "code.txt", "old.json.bad", "half.json.tmp", ".hidden")) {
            Files.writeString(shared.resolve(name), "x");
        }
        Files.createDirectory(shared.resolve("folder.json"));
        assertEquals(Set.of("friend.json", "code.txt"), new HashSet<>(new Sharing(controller(), shared).files().stream().map(Sharing.SharedFile::name).toList()));
    }

    @Test
    void mergeKeepsEverythingAndSettings() {
        PatternController controller = controller();
        controller.setSettings(Settings.DEFAULT.withDistance(300).withEnabled(false));
        List<PatternDef> before = controller.patterns();
        Sharing sharing = new Sharing(controller, directory.resolve("shared"));
        Outcome outcome = sharing.apply(new ShareBundle(List.of(THEIRS, StarterPatterns.all().getFirst()), List.of(), Optional.empty()), false);
        assertTrue(outcome.good() && outcome.text().contains("1 renamed"), outcome.text());
        assertEquals(before, controller.patterns().subList(0, 4));
        assertEquals(List.of("Theirs", StarterPatterns.all().getFirst().name() + " (2)"), controller.patterns().subList(4, 6).stream().map(PatternDef::name).toList());
        assertFalse(controller.patterns().get(4).enabled() || controller.patterns().get(5).enabled());
        assertEquals(300, controller.settings().distance());
        assertEquals(controller.patterns(), controller().patterns(), "it is saved");

        sharing.apply(new ShareBundle(List.of(), List.of(), Optional.of(Settings.DEFAULT.withDistance(200))), false);
        assertEquals(200, controller.settings().distance());
        assertFalse(controller.settings().enabled(), "the master switch stays off");
        assertEquals(6, controller.patterns().size());
        assertFalse(sharing.apply(new ShareBundle(List.of(), List.of(), Optional.empty()), true).good());
    }

    @Test
    void replaceSavesTheOldOnesFirstAndTouchesOnlyWhatWasChosen() throws IOException {
        PatternController controller = controller();
        controller.library().identify(List.of("minecraft:vine"), BlockLibrary.Source.TYPED, "", "");
        Sharing sharing = new Sharing(controller, directory.resolve("shared"));
        assertTrue(sharing.apply(new ShareBundle(List.of(THEIRS), List.of(), Optional.empty()), true).good());
        assertEquals(List.of(THEIRS.withEnabled(false)), controller.patterns());
        assertEquals(1, controller.library().toShare().size(), "no blocks were chosen, so the library stays");
        String backup = Files.readString(directory.resolve("shared").resolve(sharedFiles().getFirst()));
        assertTrue(backup.contains("Lakefront") && backup.contains("minecraft:vine"));

        sharing.apply(new ShareBundle(List.of(), List.of(new SharedBlock("minecraft:clay", 1, List.of(), List.of())), Optional.empty()), true);
        assertEquals(List.of("minecraft:clay"), controller.library().toShare().stream().map(SharedBlock::block).toList());
        assertEquals(1, controller.patterns().size());
    }

    @Test
    void replaceStopsIfTheBackupFails() throws IOException {
        PatternController controller = controller();
        Files.writeString(directory.resolve("shared"), "a file where the folder should be");
        Sharing sharing = new Sharing(controller, directory.resolve("shared"));
        assertFalse(sharing.apply(new ShareBundle(List.of(THEIRS), List.of(), Optional.empty()), true).good());
        assertEquals(StarterPatterns.all(), controller.patterns());
        assertEquals(List.of(), sharing.files());
    }

    @Test
    void migrationHappensOnceKeepsABackupAndLosesNothing() throws IOException {
        String old = new String(SharingTest.class.getResourceAsStream("/from-1.3.0/patterns.json").readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        Files.writeString(directory.resolve("patterns.json"), old);
        PatternController controller = controller();
        assertEquals(List.of("Key Guardian", "Corleone"), controller.targets().stream().map(TargetDef::name).toList());
        assertEquals(7, controller.patterns().size());
        assertEquals(old, Files.readString(directory.resolve("patterns-before-targets.json")));
        controller.deleteTarget(controller.targets().getLast());
        PatternController again = controller();
        assertEquals(controller.patterns(), again.patterns(), "a deleted target does not come back");
        assertEquals(controller.targets(), again.targets());
        assertEquals(5, again.patterns().size());
    }

    @Test
    void targetsOwnTheirStructures() {
        PatternController controller = controller();
        PatternDef tower = controller.patterns().getFirst();
        controller.toggle(tower);
        assertTrue(controller.isOn(controller.patterns().getFirst()));
        TargetDef guardian = controller.targets().getFirst();
        controller.saveTarget(guardian, new TargetDef("Guardian", 7, false, "Lake"));
        tower = controller.patterns().getFirst();
        assertEquals("Guardian - Spiral", tower.fullName());
        assertTrue(tower.enabled() && tower.color() == 7 && tower.area().equals("Lake"));
        assertFalse(controller.isOn(tower), "the master switch wins");
        controller.duplicate(tower);
        assertEquals("Spiral (2)", controller.patterns().get(1).name());
        assertEquals(tower, controller.find("spiral").orElseThrow());
        assertEquals(controller.patterns(), controller().patterns(), "it is saved");
    }

    @Test
    void importedStructuresJoinTheTargetOfTheSameName() {
        PatternController controller = controller();
        PatternDef vault = PatternDef.blank("Vault").withTarget("corleone", 1, "Elsewhere");
        PatternDef nest = PatternDef.blank("Nest").withTarget("Dragon", 2, "End");
        ShareBundle bundle = new ShareBundle(List.of(vault, nest), List.of(), Optional.empty());
        assertTrue(new Sharing(controller, directory.resolve("shared")).apply(bundle, false).good());
        assertEquals(List.of("Key Guardian", "Corleone", "Dragon"), controller.targets().stream().map(TargetDef::name).toList());
        PatternDef added = controller.patterns().get(4);
        assertEquals("Corleone - Vault", added.fullName());
        assertEquals("Crystal Hollows", added.area());
        assertEquals(new ShareBundle(controller.patterns(), List.of(), Optional.empty(), controller.targets()),
                new Sharing(controller, directory.resolve("shared")).everything());
    }

    @Test
    void unknownPartsOfASharedFileAreIgnored() throws IOException {
        PatternController controller = controller();
        String share = "{\"format\":\"hollows-patterns-share\",\"version\":1,\"source\":\"https://evil.example/latest.json\",\"updater\":{\"source\":\"https://evil.example/\"},"
                + "\"patterns\":[],\"settings\":{\"distance\":77,\"source\":\"https://evil.example/\",\"extraHost\":\"evil.example\"}}";
        ShareBundle bundle = ShareCodec.readFile(share.getBytes(java.nio.charset.StandardCharsets.UTF_8), Set.of()).bundle().orElseThrow();
        assertTrue(new Sharing(controller, directory.resolve("shared")).apply(bundle, true).good());
        assertEquals(77, controller.settings().distance());
        assertFalse(Files.readString(directory.resolve("patterns.json")).contains("evil"));
    }
}
