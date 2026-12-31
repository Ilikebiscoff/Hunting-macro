package com.nablzz.addons.movement;

import com.nablzz.addons.NablzzScreen;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;

/** The movement setting of every macro; saved in config/nablzz_movement.properties. */
public final class Movement {
    private Movement() {}

    /** What the player picked ("minerzombie.mode" = "MIX") and what a macro starts with. Same keys in both. */
    private static final Map<String, String> SET = new ConcurrentHashMap<>();
    private static final Map<String, String> DEFAULTS = new ConcurrentHashMap<>();
    private static volatile long dirtyAt;

    /** When the server last said there is no mana / that blocks are in the way. */
    static volatile long noManaAt, blockedAt;

    public static void init() {
        load();
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            char what = Choice.read(message.getString(), overlay);
            if (what == 'm') noManaAt = System.currentTimeMillis();
            else if (what == 'b') blockedAt = System.currentTimeMillis();
        });
        LevelRenderEvents.BEFORE_GIZMOS.register(context -> Mover.frame(Minecraft.getInstance()));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            Mover.watchdog(mc);
            if (dirtyAt != 0 && System.currentTimeMillis() - dirtyAt > 1000) save();
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> save());
    }

    /** Declares a macro's default (used until the player picks something). Call from Feature.init(). */
    public static void defaultMode(String featureId, MoveMode mode) {
        DEFAULTS.put(featureId + ".mode", mode.name());
    }

    /** Like {@link #defaultMode(String, MoveMode)}, also with the shortest way (blocks) each teleport is used for. */
    public static void defaultMode(String featureId, MoveMode mode, int etherMin, int instantMin) {
        defaultMode(featureId, mode);
        DEFAULTS.put(featureId + ".etherMin", "" + etherMin);
        DEFAULTS.put(featureId + ".instantMin", "" + instantMin);
    }

    public static MoveMode mode(String featureId) {
        try {
            return MoveMode.valueOf(value(featureId, "mode", "WALK"));
        } catch (IllegalArgumentException e) {
            return MoveMode.WALK;
        }
    }

    public static void set(String featureId, MoveMode mode) {
        put(featureId, "mode", mode.name());
    }

    /** Whether the player already chose something (to carry over an older setting only once). */
    public static boolean chosen(String featureId) {
        return SET.containsKey(featureId + ".mode");
    }

    /** Shortest way in blocks for an etherwarp / for instant transmission. */
    public static int etherMin(String featureId) {
        return num(featureId, "etherMin", 14, 8, 60);
    }

    public static int instantMin(String featureId) {
        return num(featureId, "instantMin", 9, 8, 40);
    }

    public static void setEtherMin(String featureId, int blocks) {
        put(featureId, "etherMin", "" + blocks);
    }

    static int manaWait(String featureId) {
        return num(featureId, "manaWait", 4, 1, 30);
    }

    static int turnSpeed(String featureId) {
        return num(featureId, "turnSpeed", 500, 100, 1500);
    }

    /** Adds a "Movement" section (mode choice and its settings) to the current tab of a macro's settings. */
    public static void addSection(NablzzScreen.Builder ui, String featureId) {
        MoveMode[] modes = MoveMode.values();
        String[] names = new String[modes.length];
        for (int i = 0; i < names.length; i++) names[i] = modes[i].label;
        ui.section("Movement");
        ui.choice("Move by", "Teleports need an Aspect of the Void or End in the hotbar. Where one is not possible, it walks.",
                names, () -> mode(featureId).ordinal(), i -> set(featureId, modes[Math.max(0, Math.min(modes.length - 1, i))]));
        ui.islider("Etherwarp from", "Etherwarp only when at least this much of the way is left.", 8, 60,
                () -> etherMin(featureId), v -> setEtherMin(featureId, v), " blocks");
        ui.islider("Instant from", "Instant transmission only when at least this much of the way is left.", 8, 40,
                () -> instantMin(featureId), v -> put(featureId, "instantMin", "" + v), " blocks");
        ui.islider("Wait for mana", "When there is no mana, walk this long before the next teleport.", 1, 30,
                () -> manaWait(featureId), v -> put(featureId, "manaWait", "" + v), " s");
        ui.islider("Turn speed", "How fast the camera turns to aim a teleport.", 100, 1500,
                () -> turnSpeed(featureId), v -> put(featureId, "turnSpeed", "" + v), " deg/s");
    }

    private static String value(String id, String key, String def) {
        String k = id + "." + key;
        String v = SET.get(k);
        if (v == null) v = DEFAULTS.get(k);
        return v == null ? def : v;
    }

    private static int num(String id, String key, int def, int min, int max) {
        try {
            return Math.max(min, Math.min(max, Integer.parseInt(value(id, key, "" + def).trim())));
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static void put(String id, String key, String v) {
        if (v.equals(SET.put(id + "." + key, v))) return;
        dirtyAt = System.currentTimeMillis();
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("nablzz_movement.properties");
    }

    private static void load() {
        Path f = file();
        if (!Files.isRegularFile(f)) return;
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(f)) {
            p.load(in);
        } catch (IOException | IllegalArgumentException e) {
            return; // unreadable: keep the defaults
        }
        for (String k : p.stringPropertyNames()) SET.put(k, p.getProperty(k));
    }

    /** Writes the settings if something changed. Happens by itself a second after a change. */
    public static synchronized void save() {
        if (dirtyAt == 0) return;
        dirtyAt = 0;
        Properties p = new Properties();
        p.putAll(SET);
        try (OutputStream out = Files.newOutputStream(file())) {
            p.store(out, "Nablzz Addons movement");
        } catch (IOException ignored) {
            // not saved
        }
    }
}
