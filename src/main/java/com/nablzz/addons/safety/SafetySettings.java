package com.nablzz.addons.safety;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.Map;
import java.util.Properties;

/** Settings of the safety section, in config/nablzz_safety.properties. */
final class SafetySettings {
    private SafetySettings() {}

    static boolean enabled = true;
    private static final Map<Safety.Event, Boolean> EVENTS = new EnumMap<>(Safety.Event.class);

    static double minBlocks = 3;
    static int minDegrees = 10, smallMoves = 6, lowHealth = 30;

    static boolean sound = true, banner = true;
    static int soundVolume = 100, soundRepeats = 3;

    static boolean reconnect = true;
    static int reconnectTries = 10;

    static boolean on(Safety.Event e) {
        return EVENTS.getOrDefault(e, e.byDefault);
    }

    static void set(Safety.Event e, boolean on) {
        EVENTS.put(e, on);
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("nablzz_safety.properties");
    }

    static void load() {
        Path f = file();
        if (!Files.isRegularFile(f)) return;
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(f)) {
            p.load(in);
        } catch (IOException | IllegalArgumentException e) {
            return; // keep defaults
        }
        enabled = bool(p, "enabled", enabled);
        for (Safety.Event e : Safety.Event.values()) set(e, bool(p, "event." + e.name(), e.byDefault));
        minBlocks = num(p, "minBlocks", minBlocks, 0.5, 20);
        minDegrees = (int) num(p, "minDegrees", minDegrees, 1, 180);
        smallMoves = (int) num(p, "smallMoves", smallMoves, 0, 30);
        lowHealth = (int) num(p, "lowHealth", lowHealth, 1, 95);
        sound = bool(p, "sound", sound);
        banner = bool(p, "banner", banner);
        soundVolume = (int) num(p, "soundVolume", soundVolume, 0, 100);
        soundRepeats = (int) num(p, "soundRepeats", soundRepeats, 1, 20);
        reconnect = bool(p, "reconnect", reconnect);
        reconnectTries = (int) num(p, "reconnectTries", reconnectTries, 1, 30);
    }

    static void save() {
        Properties p = new Properties();
        p.setProperty("enabled", "" + enabled);
        for (Safety.Event e : Safety.Event.values()) p.setProperty("event." + e.name(), "" + on(e));
        p.setProperty("minBlocks", "" + minBlocks);
        p.setProperty("minDegrees", "" + minDegrees);
        p.setProperty("smallMoves", "" + smallMoves);
        p.setProperty("lowHealth", "" + lowHealth);
        p.setProperty("sound", "" + sound);
        p.setProperty("banner", "" + banner);
        p.setProperty("soundVolume", "" + soundVolume);
        p.setProperty("soundRepeats", "" + soundRepeats);
        p.setProperty("reconnect", "" + reconnect);
        p.setProperty("reconnectTries", "" + reconnectTries);
        try (OutputStream out = Files.newOutputStream(file())) {
            p.store(out, "Nablzz Addons - safety");
        } catch (IOException ignored) {
            // not saved
        }
    }

    private static boolean bool(Properties p, String key, boolean def) {
        String v = p.getProperty(key);
        return v == null ? def : Boolean.parseBoolean(v.trim());
    }

    private static double num(Properties p, String key, double def, double min, double max) {
        try {
            double v = Double.parseDouble(p.getProperty(key, "" + def).trim());
            return Double.isNaN(v) ? def : Math.max(min, Math.min(max, v));
        } catch (NumberFormatException e) {
            return def;
        }
    }
}
