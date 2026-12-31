package com.nablzz.addons.hollows;

import com.nablzz.addons.Feature;
import com.nablzz.addons.NablzzScreen;
import com.nablzz.addons.Ui;
import dev.hollowswaypoints.Config;
import dev.hollowswaypoints.HollowsWaypoints;
import dev.hollowswaypoints.QuickSettings;
import dev.hollowswaypoints.feature.PatternFeatures;
import dev.hollowswaypoints.feature.PatternFeatures.Boss;
import net.minecraft.client.Minecraft;

import java.util.function.Consumer;

/**
 * Hollows Waypoints: marks the Key Guardian, Boss Corleone and places where they may spawn. Display only, sends nothing to
 * the server. The everyday switches are here; structures, recording, sharing and the rest are in its own full menu (key R).
 */
public final class HollowsFeature implements Feature {
    private static final String[] GOALS = {"Any", "1", "2"};

    /** Only then the file is written, so that a file that could not be read is not replaced by just closing the screen. */
    private boolean changed;

    @Override
    public String id() {
        return "hollows";
    }

    @Override
    public String name() {
        return "Hollows Waypoints";
    }

    @Override
    public String description() {
        return "Marks the Key Guardian, Corleone and where they may spawn.";
    }

    @Override
    public String island() {
        return "Crystal Hollows";
    }

    @Override
    public String category() {
        return "Visuals";
    }

    @Override
    public void init() {
        HollowsWaypoints.start();
    }

    @Override
    public boolean isRunning() {
        return false;
    }

    @Override
    public String status() {
        return HollowsWaypoints.config().enabled ? "on, " + HollowsWaypoints.quick().foundCount() + " found" : "off";
    }

    @Override
    public void start(Minecraft mc) {
    }

    @Override
    public void stop(Minecraft mc) {
    }

    @Override
    public boolean hasRunButton() {
        return false;
    }

    private <T> Consumer<T> changing(Consumer<T> set) {
        return value -> {
            set.accept(value);
            changed = true;
        };
    }

    @Override
    public void buildScreen(NablzzScreen.Builder ui) {
        Config config = HollowsWaypoints.config();
        QuickSettings quick = HollowsWaypoints.quick();

        // ---- Waypoints
        ui.tab("Waypoints", "W");
        ui.section("Show");
        ui.toggle("Show waypoints", "Hides or shows every mark in the world. Same as its key (H by default).", () -> config.enabled, changing(v -> config.enabled = v));
        ui.toggle("Key Guardian", "Look for the Key Guardian.", () -> quick.isOn(Boss.GUARDIAN), v -> quick.setOn(Boss.GUARDIAN, v));
        ui.toggle("Boss Corleone", "Look for Boss Corleone.", () -> quick.isOn(Boss.CORLEONE), v -> quick.setOn(Boss.CORLEONE, v));
        ui.toggle("See through walls", "Off = only what you could see yourself.", quick::seesThroughWalls, quick::setSeesThroughWalls);
        ui.info("State", "What is on this lobby's list.", this::status);
        ui.section("Structure search");
        ui.toggle("Search for structures", "Looks for places where they may spawn. A match is a possible spawn, not proof.", quick::isSearching, on -> {
            quick.setSearchOn(on);
            if (on && !quick.isSearching()) {
                ui.flash("Turn on Key Guardian or Corleone first.");
            }
        });
        ui.info("Searching for", "Whose structures are searched.", quick::searchState);
        ui.info("Search status", "What the search is doing.", quick::searchStatus);
        ui.section("Full menu");
        ui.button("Structures, recording, sharing, advanced", "Opens the full Hollows menu. Same as its key (R by default).", "Open the full menu", true, () -> {
            ui.closeScreen();
            HollowsWaypoints.openMenu();
        });

        // ---- Hunt
        ui.tab("Hunt", "H");
        ui.section("Goal for one lobby");
        ui.choice("Key Guardians", "How many you want. Any = you don't care.", GOALS, () -> config.goalGuardians,
                v -> changing((Integer n) -> config.goalGuardians = n).accept(v));
        ui.choice("Corleones", "How many you want. Any = you don't care.", GOALS, () -> config.goalCorleones,
                v -> changing((Integer n) -> config.goalCorleones = n).accept(v));
        ui.section("This lobby");
        ui.info("Key Guardian", "Found here so far.", () -> quick.progress(Boss.GUARDIAN), Ui.TEXT);
        ui.info("Corleone", "Found here so far.", () -> quick.progress(Boss.CORLEONE), Ui.TEXT);
        ui.section("Alerts");
        ui.toggle("Goal alert", "A message when a lobby has all you want.", () -> config.goalAlert, changing(v -> config.goalAlert = v));
        ui.toggle("Play a sound", "Only with the goal alert on.", () -> config.alertSound, changing(v -> config.alertSound = v));
        ui.toggle("Goal counter", "Shows your goal while you play, once you set one.", () -> config.hud, changing(v -> config.hud = v));

        // ---- Distance
        ui.tab("Distance", "D");
        ui.section("Farther away is hidden");
        ui.dslider("Bosses and own waypoints", "1000 covers the whole Crystal Hollows.", Config.MIN_SHOW_DISTANCE, Config.MAX_SHOW_DISTANCE, 10,
                () -> config.showDistance, v -> changing((Integer n) -> config.showDistance = n).accept((int) Math.round(v)), "%.0f blocks");
        ui.dslider("Structures", "Also how far it searches.", PatternFeatures.MIN_SEARCH_DISTANCE, PatternFeatures.MAX_SEARCH_DISTANCE, 10,
                quick::searchDistance, v -> quick.setSearchDistance((int) Math.round(v)), "%.0f blocks");
    }

    @Override
    public void report(Consumer<String> out) {
        Config config = HollowsWaypoints.config();
        QuickSettings quick = HollowsWaypoints.quick();
        out.accept("waypoints " + status() + ", through walls " + config.throughWalls + ", distance " + config.showDistance);
        out.accept("Key Guardian " + quick.isOn(Boss.GUARDIAN) + " (" + quick.progress(Boss.GUARDIAN) + "), Corleone " + quick.isOn(Boss.CORLEONE)
                + " (" + quick.progress(Boss.CORLEONE) + ")");
        out.accept("structure search " + quick.searchState() + ", distance " + quick.searchDistance() + ", " + quick.searchStatus());
    }

    @Override
    public void saveSettings() {
        if (changed) {
            changed = false;
            HollowsWaypoints.saveConfig();
        }
    }
}
