package dev.hollowswaypoints;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hollowswaypoints.feature.PatternFeatures;
import dev.hollowswaypoints.feature.PatternFeatures.Boss;
import dev.hollowswaypoints.feature.PatternFeatures.Group;
import dev.hollowswaypoints.feature.PatternFeatures.Structure;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class QuickSettingsTest {
    @TempDir
    private Path folder;
    private final Config config = new Config();
    private final Set<Boss> groupsOn = EnumSet.allOf(Boss.class);
    private final Set<Boss> structuresOn = EnumSet.noneOf(Boss.class);
    /** On from the start, as in the real settings, although no structure is. */
    private boolean searchOn = true;
    private int saved;
    private QuickSettings quick;

    private final PatternFeatures patterns = (PatternFeatures) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {PatternFeatures.class},
            (proxy, method, args) -> switch (method.getName()) {
                case "isSearchOn" -> searchOn;
                case "setSearchOn" -> {
                    searchOn = (boolean) args[0];
                    yield null;
                }
                case "isBossOn" -> groupsOn.contains(args[0]);
                case "setBossOn" -> {
                    setBossOn((Boss) args[0], (boolean) args[1]);
                    yield null;
                }
                case "useShippedStructures" -> {
                    setBossOn((Boss) args[0], true);
                    structuresOn.add((Boss) args[0]);
                    yield null;
                }
                case "groups" -> Arrays.stream(Boss.values()).map(boss -> new Group(boss.name(), boss.name(), 0, groupsOn.contains(boss), Optional.of(boss),
                        List.of(new Structure("s", "s", structuresOn.contains(boss), true, "")))).toList();
                case "finds" -> List.of();
                default -> throw new AssertionError(method);
            });

    private void setBossOn(Boss boss, boolean on) {
        if (on) {
            groupsOn.add(boss);
            searchOn = true;
        } else {
            groupsOn.remove(boss);
        }
    }

    @BeforeEach
    void create() {
        quick = new QuickSettings(config, new WaypointStore(folder.resolve("waypoints.json")), new LobbyHunt(folder.resolve("lobbies.json"), () -> 0),
                patterns, () -> saved++);
    }

    @Test
    void theSearchIsOnlyOnWhenSomethingIsSearched() {
        assertFalse(quick.isSearching());
        assertEquals("off", quick.searchState());
        quick.setSearchOn(true);
        assertTrue(quick.isSearching());
        assertEquals("on", quick.searchState());
        quick.setSearchOn(false);
        assertEquals("off", quick.searchState());
        assertEquals(EnumSet.allOf(Boss.class), structuresOn, "which ones were on is kept");
    }

    @Test
    void oneBoss() {
        quick.setOn(Boss.CORLEONE, false);
        assertFalse(quick.isOn(Boss.CORLEONE) || config.isOn(Config.BuiltIn.CORLEONE));
        assertEquals(1, saved);
        quick.setSearchOn(true);
        assertEquals("on", quick.searchState());
        quick.setOn(Boss.CORLEONE, true);
        assertEquals("only Key Guardian", quick.searchState());
    }

    @Test
    void nothingToSearchWithoutABoss() {
        quick.setOn(Boss.GUARDIAN, false);
        quick.setOn(Boss.CORLEONE, false);
        quick.setSearchOn(true);
        assertFalse(quick.isSearching());
    }

    @Test
    void progressAndCount() {
        assertEquals("0 found", quick.progress(Boss.GUARDIAN));
        config.goalGuardians = 2;
        assertEquals("0 of 2", quick.progress(Boss.GUARDIAN));
        assertEquals(0, quick.foundCount());
    }
}
