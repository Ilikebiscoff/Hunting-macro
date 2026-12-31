package dev.hollowswaypoints;

import com.mojang.blaze3d.platform.InputConstants;
import dev.hollows.debugdump.DebugDump;
import dev.hollows.patterns.HollowsPatternsClient;
import dev.hollowswaypoints.feature.Menu;
import dev.hollowswaypoints.feature.PatternFeatures;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/** Starts everything and marks the mobs. Only looks at what the client already knows; never sends anything to the server. */
public final class HollowsWaypoints {
    /** Of the config folder, the keys and their names. The same as when this was a mod of its own, so that everything carries over. */
    public static final String ID = "hollows-waypoints";
    static final int MANUAL_COLOR = 0xFFFFFF55;
    private static final int SCAN_EVERY_TICKS = 5;

    private static Path configFile;
    private static Config config;
    private static WaypointStore store;
    private static LobbyHunt hunt;
    private static WaypointRenderer renderer;
    private static KeyMapping toggleKey;
    private static KeyMapping guiKey;
    private static PatternFeatures patterns;
    private static QuickSettings quick;
    private static MenuPages pages;
    private static boolean openGui;
    private static int ticks;

    private HollowsWaypoints() {
    }

    /** Called once, when the game starts. */
    public static void start() {
        Path folder = FabricLoader.getInstance().getConfigDir().resolve(ID);
        configFile = folder.resolve("config.json");
        config = WaypointStore.readJson(configFile, Config.class);
        if (config == null) {
            config = new Config();
            if (!Files.exists(configFile)) {
                saveConfig();
            }
        }
        config.sanitize();
        store = new WaypointStore(folder.resolve("waypoints.json"));
        hunt = new LobbyHunt(folder.resolve("lobbies-seen.json"), System::currentTimeMillis);

        KeyMapping.Category keys = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(ID, "main"));
        guiKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.hollows-waypoints.gui", InputConstants.KEY_R, keys));
        toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.hollows-waypoints.toggle", InputConstants.KEY_H, keys));
        patterns = HollowsPatternsClient.register(new GameMenu(), keys);
        quick = new QuickSettings(config, store, hunt, patterns, HollowsWaypoints::saveConfig);
        pages = new MenuPages(config, quick, store, hunt, patterns, DebugDump.register(keys), guiKey, toggleKey, HollowsWaypoints::saveConfig);

        BossColors.adopt(config, patterns, HollowsWaypoints::saveConfig);
        ClientTickEvents.END_CLIENT_TICK.register(HollowsWaypoints::tick);
        ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register((client, level) -> leaveLobby());
        ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> client.execute(HollowsWaypoints::leaveLobby));
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> leaveLobby());
        ClientSendMessageEvents.ALLOW_COMMAND.register(HollowsWaypoints::allowCommand);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(ID, "goal"), (graphics, delta) -> HuntHud.draw(graphics, config, hunt));
        renderer = new WaypointRenderer(config);
        LevelExtractionEvents.END_EXTRACTION.register(context -> renderer.render(Minecraft.getInstance(), context.camera().position(),
                config.enabled ? store.all().stream().filter(config::shows).toList() : List.of()));
    }

    /** What the other features may do with the menu. */
    private static final class GameMenu implements Menu {
        @Override
        public void open() {
            openMenu();
        }

        @Override
        public void close() {
            Minecraft.getInstance().gui.setScreen(null);
        }

        @Override
        public boolean waypointsShown() {
            return config.enabled;
        }
    }

    /** Opens the full menu on the next tick, once the screen that asked for it is closed. */
    public static void openMenu() {
        openGui = true;
    }

    public static Config config() {
        return config;
    }

    public static QuickSettings quick() {
        return quick;
    }

    public static void saveConfig() {
        WaypointStore.writeJson(configFile, config);
    }

    // For the game test.

    public static List<Waypoint> waypoints() {
        return store.all();
    }

    public static boolean enabled() {
        return config.enabled;
    }

    public static PatternFeatures patterns() {
        return patterns;
    }

    public static int drawn() {
        return renderer.drawn();
    }

    public static int goalAlerts() {
        return hunt.alerts();
    }

    public static int lobbiesRecognised() {
        return hunt.recognised();
    }

    private static void leaveLobby() {
        store.leaveLobby();
        hunt.leave();
    }

    private static boolean allowCommand(String command) {
        if (!OldCommands.isOld(command)) {
            return true;
        }
        Minecraft client = Minecraft.getInstance();
        if (client.player != null) {
            client.player.sendSystemMessage(message(guiKey.isUnbound()
                    ? "Set a key for the menu in Options > Controls > Key Binds"
                    : "Press " + guiKey.getTranslatedKeyMessage().getString() + " to open the menu"));
        }
        return false;
    }

    private static void tick(Minecraft client) {
        while (toggleKey.consumeClick()) {
            config.enabled = !config.enabled;
            saveConfig();
            if (client.player != null) {
                client.player.sendOverlayMessage(Component.literal("Waypoints " + (config.enabled ? "on" : "off")));
            }
        }
        while (guiKey.consumeClick()) {
            openGui = true;
        }
        if (openGui && client.player != null) {
            client.gui.setScreen(new MenuScreen(pages));
        }
        openGui = false;

        if (client.level == null || client.player == null) {
            if (store.hasLobby() || !store.all().isEmpty()) {
                // The last tick before leaving may have marked something again.
                leaveLobby();
            }
            return;
        }
        if (++ticks % SCAN_EVERY_TICKS != 0) {
            return;
        }
        BossColors.apply(config, patterns);
        if (!store.hasLobby()) {
            enterLobby(client);
        }
        markMobs(client);
        if (hunt.update(count(Config.BuiltIn.GUARDIAN), count(Config.BuiltIn.CORLEONE), config.goalGuardians, config.goalCorleones)
                && config.goalAlert) {
            if (config.alertSound) {
                client.player.playSound(SoundEvents.PLAYER_LEVELUP, 1.0F, 1.0F);
            }
            client.player.sendOverlayMessage(Component.literal("Goal met in this lobby"));
            client.player.sendSystemMessage(message("Goal met in this lobby"));
        }
    }

    private static void enterLobby(Minecraft client) {
        String id = LobbyId.read(client.level);
        if (id == null) {
            return;
        }
        store.enterLobby(id);
        String seenBefore = hunt.enter(id);
        if (seenBefore != null) {
            client.player.sendSystemMessage(message(seenBefore));
        }
    }

    private static void markMobs(Minecraft client) {
        for (Entity entity : client.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity) || entity == client.player) {
                continue;
            }
            Config.Target target = config.find(entity.getDisplayName().getString());
            if (target == null || !target.enabled || !config.throughWalls && !client.player.hasLineOfSight(entity)) {
                continue;
            }
            Waypoint seen = new Waypoint(target.label(), entity.getX(), entity.getY(), entity.getZ(), target.rgb(), true);
            if (store.sighted(seen)) {
                client.player.sendSystemMessage(message("Found " + seen.name() + " at " + seen.coords()));
            }
        }
    }

    private static int count(Config.BuiltIn builtIn) {
        String label = config.labelOf(builtIn);
        return (int) store.all().stream().filter(w -> w.auto() && w.name().equals(label)).count();
    }

    private static Component message(String text) {
        return Component.literal("[Waypoints] " + text);
    }
}
