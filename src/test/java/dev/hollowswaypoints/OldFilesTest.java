package dev.hollowswaypoints;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Files as versions 1.0.0 to 1.4.0 wrote them; the waypoint part did not change in between. */
class OldFilesTest {
    @TempDir
    private Path folder;

    @Test
    void settingsAreKept() throws Exception {
        Path file = Files.writeString(folder.resolve("config.json"), """
                {"enabled": false, "throughWalls": false, "goalGuardians": 2, "goalCorleones": 1, "goalAlert": false, "alertSound": false, "hud": false,
                 "counterPosition": "TOP_RIGHT", "beam": false, "box": false, "labelSize": 1.5, "showDistance": 300, "accent": "PURPLE",
                 "targets": [
                  {"matches": ["Key Guardian", "KG"], "label": "Key Guardian", "color": "#5599FF", "builtIn": "GUARDIAN"},
                  {"matches": ["Boss Corleone"], "label": "Boss Corleone", "color": "#FF55FF", "builtIn": "CORLEONE"},
                  {"matches": ["Yeti"], "label": "Cold", "color": "#FFFFFF"}]}
                """);
        Config config = WaypointStore.readJson(file, Config.class);
        config.sanitize();
        assertFalse(config.enabled || config.throughWalls || config.goalAlert || config.alertSound || config.hud || config.beam || config.box);
        assertEquals(List.of(2, 1, 300), List.of(config.goalGuardians, config.goalCorleones, config.showDistance));
        assertEquals(1.5F, config.labelSize);
        assertEquals(Config.Accent.PURPLE, config.accent);
        assertEquals(Config.Corner.TOP_RIGHT, config.counterPosition);
        assertEquals(List.of("Key Guardian", "Boss Corleone", "Cold"), config.targets.stream().map(Config.Target::label).toList());
        assertEquals("#5599FF", config.targets.getFirst().color);
        assertTrue(config.targets.stream().allMatch(target -> target.enabled), "nothing that was marked stops being marked");
        assertFalse(config.exactNumbers);

        // Written and read again.
        config.setOn(Config.BuiltIn.CORLEONE, false);
        WaypointStore.writeJson(file, config);
        Config again = WaypointStore.readJson(file, Config.class);
        again.sanitize();
        assertTrue(again.isOn(Config.BuiltIn.GUARDIAN));
        assertFalse(again.isOn(Config.BuiltIn.CORLEONE));
    }

    @Test
    void theSingleNameOfTheFirstVersionIsKept() throws Exception {
        Path file = Files.writeString(folder.resolve("config.json"), "{\"targets\": [{\"match\": \"Key Guardian\", \"label\": \"Guard\", \"color\": \"#55FF55\"}]}");
        Config config = WaypointStore.readJson(file, Config.class);
        config.sanitize();
        assertEquals("Guard", config.target(Config.BuiltIn.GUARDIAN).label());
        assertFalse(config.isOn(Config.BuiltIn.CORLEONE), "deleted by the player");
        config.setOn(Config.BuiltIn.CORLEONE, true);
        assertEquals("Boss Corleone", config.target(Config.BuiltIn.CORLEONE).label());
    }

    @Test
    void aBossThatIsOffIsHiddenButKept() {
        Config config = new Config();
        Waypoint seen = new Waypoint("Boss Corleone", 1, 2, 3, 0, true);
        config.setOn(Config.BuiltIn.CORLEONE, false);
        assertFalse(config.shows(seen));
        assertTrue(config.shows(new Waypoint("Boss Corleone", 1, 2, 3, 0, false)), "the player's own waypoint");
        assertTrue(config.shows(new Waypoint("Key Guardian", 1, 2, 3, 0, true)));
        config.setOn(Config.BuiltIn.CORLEONE, true);
        assertTrue(config.shows(seen));
    }
}
