package dev.hollowswaypoints;

import dev.hollowswaypoints.feature.PatternFeatures;
import dev.hollowswaypoints.feature.PatternFeatures.Boss;
import java.util.EnumSet;
import java.util.Set;

/** The everyday switches. The Hollows menu and the Nablzz settings screen both use these, so they always agree. */
public final class QuickSettings {
    private final Config config;
    private final WaypointStore store;
    private final LobbyHunt hunt;
    private final PatternFeatures patterns;
    private final Runnable save;

    QuickSettings(Config config, WaypointStore store, LobbyHunt hunt, PatternFeatures patterns, Runnable save) {
        this.config = config;
        this.store = store;
        this.hunt = hunt;
        this.patterns = patterns;
        this.save = save;
    }

    /** Whether the boss itself or its structures are looked for. */
    public boolean isOn(Boss boss) {
        return config.isOn(BossColors.builtIn(boss)) || patterns.isBossOn(boss);
    }

    public void setOn(Boss boss, boolean on) {
        config.setOn(BossColors.builtIn(boss), on);
        save.run();
        patterns.setBossOn(boss, on);
    }

    Set<Boss> onBosses() {
        Set<Boss> on = EnumSet.noneOf(Boss.class);
        for (Boss boss : Boss.values()) {
            if (isOn(boss)) {
                on.add(boss);
            }
        }
        return on;
    }

    /** The bosses of which at least one structure is really searched. */
    Set<Boss> searchedBosses() {
        Set<Boss> searched = EnumSet.noneOf(Boss.class);
        if (patterns.isSearchOn()) {
            patterns.groups().stream().filter(group -> group.boss().isPresent() && isSearched(group)).forEach(group -> searched.add(group.boss().get()));
        }
        return searched;
    }

    private static boolean isSearched(PatternFeatures.Group group) {
        return group.on() && group.structures().stream().anyMatch(s -> s.on() && s.ready());
    }

    /** Whether any structure is really searched, not just whether the switch is on. */
    public boolean isSearching() {
        return patterns.isSearchOn() && patterns.groups().stream().anyMatch(QuickSettings::isSearched);
    }

    /** On: also switches on the structures of the bosses that are on, if they have none on. Off: which ones were on is kept. */
    public void setSearchOn(boolean on) {
        patterns.setSearchOn(on);
        if (on) {
            onBosses().forEach(patterns::useShippedStructures);
        }
    }

    /** "on", "off" or the one boss whose structures are searched. */
    public String searchState() {
        Set<Boss> searched = searchedBosses();
        if (searched.isEmpty()) {
            return isSearching() ? "only your own structures" : "off";
        }
        return searched.equals(onBosses()) ? "on" : "only " + (searched.contains(Boss.GUARDIAN) ? "Key Guardian" : "Corleone");
    }

    /** What the search is doing now; may be empty. */
    public String searchStatus() {
        return isSearching() ? patterns.status() : "off";
    }

    public int searchDistance() {
        return patterns.searchDistance();
    }

    public void setSearchDistance(int blocks) {
        if (blocks != searchDistance()) {
            patterns.setSearchDistance(blocks);
        }
    }

    public boolean seesThroughWalls() {
        return config.throughWalls;
    }

    /** For bosses and structures alike. */
    public void setSeesThroughWalls(boolean on) {
        config.throughWalls = on;
        save.run();
        patterns.setSeesThroughWalls(on);
    }

    /** Everything on the list of places in this lobby. */
    public int foundCount() {
        return (int) store.all().stream().filter(config::shows).count() + patterns.finds().size();
    }

    /** Such as "1 of 2". */
    public String progress(Boss boss) {
        return boss == Boss.GUARDIAN ? progress(hunt.guardians(), config.goalGuardians) : progress(hunt.corleones(), config.goalCorleones);
    }

    private static String progress(int found, int goal) {
        return goal == 0 ? found + " found" : found + " of " + goal;
    }
}
