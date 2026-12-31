package com.nablzz.addons;

import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The list of registered features, in the order they show up in the settings screen. */
public final class Features {
    private Features() {}

    private static final List<Feature> ALL = new ArrayList<>();

    public static void register(Feature f) {
        ALL.add(f);
        f.init();
    }

    public static List<Feature> all() {
        return Collections.unmodifiableList(ALL);
    }

    public static Feature byId(String id) {
        for (Feature f : ALL) if (f.id().equals(id)) return f;
        return null;
    }

    /** Index of a feature in the list, or -1. */
    public static int indexOf(String id) {
        for (int i = 0; i < ALL.size(); i++) if (ALL.get(i).id().equals(id)) return i;
        return -1;
    }

    /** Visuals (waypoints ...) do nothing to the player: they stay on next to a macro. */
    public static boolean isVisual(Feature f) {
        return f.category().equals("Visuals");
    }

    /** The macro that is running (or waiting to run), or null. */
    public static Feature running() {
        for (Feature f : ALL) if (!isVisual(f) && f.isRunning()) return f;
        return null;
    }

    /** Called by a feature just before it starts: every other running macro is stopped (only one at a time). */
    public static void starting(String id, Minecraft mc) {
        for (Feature f : ALL) if (!f.id().equals(id) && !isVisual(f) && f.isRunning()) f.stop(mc);
    }

    /** Stops every macro; one that fails to stop does not keep the others running. */
    public static void stopAll(Minecraft mc) {
        for (Feature f : ALL) {
            if (isVisual(f)) continue;
            try {
                f.stop(mc);
            } catch (RuntimeException e) {
                Report.event("[Nablzz] " + f.name() + " failed to stop: " + e);
            }
        }
    }

    public static void saveAll() {
        for (Feature f : ALL) f.saveSettings();
    }
}
