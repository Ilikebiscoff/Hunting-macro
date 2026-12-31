package dev.hollowswaypoints;

import dev.hollowswaypoints.feature.PatternFeatures;
import dev.hollowswaypoints.feature.PatternFeatures.Boss;
import java.util.Locale;
import java.util.Map;

/** One colour for a boss and its structures. It is the one of the boss in the settings. */
final class BossColors {
    private static final Map<Boss, Config.BuiltIn> BOSSES = Map.of(Boss.GUARDIAN, Config.BuiltIn.GUARDIAN, Boss.CORLEONE, Config.BuiltIn.CORLEONE);

    private BossColors() {
    }

    static Config.BuiltIn builtIn(Boss boss) {
        return BOSSES.get(boss);
    }

    /** Until 1.4.0 the structures had a colour of their own. One that the player chose there wins over an untouched colour of the boss. */
    static void adopt(Config config, PatternFeatures patterns, Runnable save) {
        BOSSES.forEach((boss, builtIn) -> {
            Config.Target target = config.target(builtIn);
            if (target != null && target.rgb() == new Config().target(builtIn).rgb()) {
                patterns.chosenBossColor(boss).filter(color -> (0xFF000000 | color) != target.rgb()).ifPresent(color -> {
                    target.color = String.format(Locale.ROOT, "#%06X", color);
                    save.run();
                });
            }
        });
        apply(config, patterns);
    }

    /** Also for structures that came in with an import. Does nothing if they have it already. */
    static void apply(Config config, PatternFeatures patterns) {
        BOSSES.forEach((boss, builtIn) -> {
            if (config.target(builtIn) != null) {
                patterns.setBossColor(boss, config.target(builtIn).rgb());
            }
        });
    }
}
