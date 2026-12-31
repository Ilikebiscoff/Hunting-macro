package dev.hollows.patterns.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Compares a share with what the player has. */
public final class ShareMerge {
    private ShareMerge() {
    }

    /** The patterns in the same order, renamed where the name is taken: "Tower" becomes "Tower (2)". Case does not matter. */
    public static List<PatternDef> renamed(List<PatternDef> incoming, Collection<PatternDef> own) {
        Set<String> taken = new HashSet<>();
        own.forEach(pattern -> taken.add(key(pattern.fullName())));
        List<PatternDef> result = new ArrayList<>();
        for (PatternDef pattern : incoming) {
            String name = pattern.name();
            for (int number = 2; !taken.add(key(PatternDef.fullName(pattern.target(), name))); number++) {
                name = pattern.name() + " (" + number + ")";
            }
            result.add(pattern.withName(name).withEnabled(false));
        }
        return List.copyOf(result);
    }

    /** One line per setting that an import would change. The master switch is never imported. */
    public static List<String> settingsChanges(Settings own, Settings shared) {
        List<String> changes = new ArrayList<>();
        change(changes, "Through walls", own.throughWalls() ? "on" : "off", shared.throughWalls() ? "on" : "off");
        change(changes, "Distance", own.distance(), shared.distance());
        change(changes, "Waypoints per pattern", own.maxPerPattern(), shared.maxPerPattern());
        change(changes, "Rescan seconds", own.rescanSeconds(), shared.rescanSeconds());
        change(changes, "Block select roles", own.roles(), shared.roles());
        change(changes, "Show order highlights", own.showOrder() ? "on" : "off", shared.showOrder() ? "on" : "off");
        change(changes, "Order highlight distance", own.orderDistance(), shared.orderDistance());
        change(changes, "Order highlight blocks", own.maxOrderBlocks(), shared.maxOrderBlocks());
        return List.copyOf(changes);
    }

    private static void change(List<String> changes, String name, Object own, Object shared) {
        if (!own.equals(shared)) {
            changes.add(name + ": yours " + own + ", shared " + shared);
        }
    }

    private static String key(String name) {
        return name.toLowerCase(Locale.ROOT);
    }
}
