package com.nablzz.addons;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;

/** Settings of the settings screen itself. */
public final class Prefs {
    private Prefs() {}

    public static volatile int accentIdx = 0;
    /** Download a newer version by itself on the first world join (it runs after a restart). */
    public static volatile boolean autoUpdate = true;
    /** Start page: grouped by category instead of by island. */
    public static boolean byCategory;
    /** Start page: names of the groups that are folded up. */
    public static final Set<String> COLLAPSED = new TreeSet<>();

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("nablzzaddons.properties");
    }

    public static void init() {
        Path f = file();
        if (Files.isRegularFile(f)) {
            try (InputStream in = Files.newInputStream(f)) {
                Properties p = new Properties();
                p.load(in);
                accentIdx = Math.max(0, Math.min(Ui.ACCENTS.length - 1, Integer.parseInt(p.getProperty("accent", "0").trim())));
                AvoidPlayers.enabled = Boolean.parseBoolean(p.getProperty("avoidOn", "true").trim());
                byCategory = Boolean.parseBoolean(p.getProperty("byCategory", "false").trim());
                autoUpdate = Boolean.parseBoolean(p.getProperty("autoUpdate", "true").trim());
                for (String s : p.getProperty("collapsed", "").split("\\|")) if (!s.isBlank()) COLLAPSED.add(s);
            } catch (Exception ignored) {
                // keep defaults
            }
        }
        Ui.setAccent(accentIdx);
    }

    public static void save() {
        Properties p = new Properties();
        p.setProperty("accent", "" + accentIdx);
        p.setProperty("avoidOn", "" + AvoidPlayers.enabled);
        p.setProperty("byCategory", "" + byCategory);
        p.setProperty("autoUpdate", "" + autoUpdate);
        p.setProperty("collapsed", String.join("|", COLLAPSED));
        try (OutputStream out = Files.newOutputStream(file())) {
            p.store(out, "Nablzz Addons");
        } catch (IOException ignored) {
            // not saved
        }
    }
}
