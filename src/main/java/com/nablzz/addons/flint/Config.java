package com.nablzz.addons.flint;

import com.nablzz.addons.AvoidPlayers;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** All settings. Every public static field is stored by name in {@code config/flint-macro.json}. */
public final class Config {
    private Config() {}

    // macro
    public static boolean stayInLobby = false;
    public static boolean anyTool = false;
    public static boolean mineWhileWalking = true;
    public static boolean quickMining = true;
    public static double reach = 4.2;
    public static double turnSpeed = 260;

    // stats
    public static boolean readStats = true;
    public static boolean spreadAuto = true, fortuneAuto = true, speedAuto = true;
    public static double spread = 0, fortune = 0, speed = 100;

    // lobby
    public static boolean minFlintOn = true, maxPlayersOn = true, blacklistOn = true;
    public static int minFlint = 150, maxPlayers = 2;
    public static boolean checkPeople = true;
    public static int checkSeconds = 15;
    public static int swapCooldown = 45;
    public static boolean swapLimitOn = true;
    public static int swapLimit = 8;

    // movement
    public static boolean autoTravel = true, useRoute = true, sword = true, gapJumps = false, roam = true, pathMemory = true;
    public static boolean stuckOn = true;
    public static int stuckSeconds = 3;

    public static boolean noGravelOn = true;
    public static int noGravelSeconds = 60;

    // visuals
    public static boolean hud = true, boxes = true, pathLine = true;
    public static int hudX = 6, hudY = 6;

    // the mines: a box around them and a point inside to walk to
    public static int minX = -300, minY = 40, minZ = -360, maxX = -150, maxY = 110, maxZ = -265;
    public static double entranceX = -257, entranceY = 70, entranceZ = -327;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("flint-macro.json");
    }

    static List<Field> fields() {
        List<Field> out = new ArrayList<>();
        for (Field f : Config.class.getDeclaredFields())
            if (Modifier.isPublic(f.getModifiers()) && !Modifier.isFinal(f.getModifiers())) out.add(f);
        return out;
    }

    public static void load() {
        if (!Files.exists(file())) return;
        try {
            JsonObject o = JsonParser.parseString(Files.readString(file())).getAsJsonObject();
            for (Field f : fields()) {
                JsonElement e = o.get(f.getName());
                if (e == null || e.isJsonNull()) continue;
                try {
                    f.set(null, GSON.fromJson(e, f.getGenericType()));
                } catch (RuntimeException | IllegalAccessException bad) {
                    Chat.log("setting " + f.getName() + " ignored: " + bad.getMessage());
                }
            }
            moveBlacklist(o);
        } catch (IOException | RuntimeException e) {
            Chat.log("settings file unreadable, using defaults: " + e.getMessage());
        }
    }

    /** Older versions had their own list of names; it goes into the shared avoid list, once. */
    private static void moveBlacklist(JsonObject o) {
        if (!o.has("blacklist") || !o.get("blacklist").isJsonArray()) return;
        for (JsonElement e : o.getAsJsonArray("blacklist"))
            if (e.isJsonPrimitive() && !e.getAsString().isBlank()) AvoidPlayers.LIST.add(e.getAsString());
        save(); // writes the file without the old list
    }

    public static String json() {
        JsonObject o = new JsonObject();
        for (Field f : fields()) {
            try {
                o.add(f.getName(), GSON.toJsonTree(f.get(null)));
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
        return GSON.toJson(o);
    }

    public static void save() {
        try {
            Files.createDirectories(file().getParent());
            Files.writeString(file(), json());
        } catch (IOException e) {
            Chat.log("settings not saved: " + e.getMessage());
        }
    }

    public static boolean inMines(double x, double y, double z) {
        return x >= minX && x <= maxX + 1 && y >= minY && y <= maxY + 1 && z >= minZ && z <= maxZ + 1;
    }
}
