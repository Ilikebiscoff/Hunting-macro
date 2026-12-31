package dev.hollowswaypoints;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.hollowswaypoints.feature.PatternFeatures;
import dev.hollowswaypoints.feature.PatternFeatures.Boss;
import java.lang.reflect.Proxy;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class BossColorsTest {
    private final Map<Boss, Integer> chosen = new EnumMap<>(Boss.class);
    private final Map<Boss, Integer> now = new EnumMap<>(Boss.class);
    private int saved;
    private final PatternFeatures patterns = (PatternFeatures) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {PatternFeatures.class},
            (proxy, method, args) -> switch (method.getName()) {
                case "chosenBossColor" -> Optional.ofNullable(chosen.get(args[0]));
                case "setBossColor" -> now.put((Boss) args[0], (int) args[1] & 0xFFFFFF) == null ? null : null;
                default -> throw new AssertionError(method);
            });

    @Test
    void theStructuresTakeTheColourOfTheBoss() {
        Config config = new Config();
        BossColors.adopt(config, patterns, () -> saved++);
        assertEquals(Map.of(Boss.GUARDIAN, 0x55FF55, Boss.CORLEONE, 0xFF55FF), now);
        assertEquals(0, saved);
    }

    @Test
    void aColourChosenForTheStructuresIsKept() {
        chosen.put(Boss.CORLEONE, 0x123456);
        Config config = new Config();
        BossColors.adopt(config, patterns, () -> saved++);
        assertEquals("#123456", config.target(Config.BuiltIn.CORLEONE).color);
        assertEquals(Map.of(Boss.GUARDIAN, 0x55FF55, Boss.CORLEONE, 0x123456), now);
        assertEquals(1, saved);
    }

    @Test
    void aColourChosenForTheBossWins() {
        chosen.put(Boss.CORLEONE, 0x123456);
        Config config = new Config();
        config.target(Config.BuiltIn.CORLEONE).color = "#FFAA00";
        BossColors.adopt(config, patterns, () -> saved++);
        assertEquals(0xFFAA00, now.get(Boss.CORLEONE));
        assertEquals(0, saved);
    }
}
