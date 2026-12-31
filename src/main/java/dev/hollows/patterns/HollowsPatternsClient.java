package dev.hollows.patterns;

import com.mojang.blaze3d.platform.InputConstants;
import dev.hollowswaypoints.feature.Menu;
import dev.hollowswaypoints.feature.PatternFeatures;
import java.nio.file.Path;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/**
 * The structure search. Read-only: reads chunks and the scoreboard, draws waypoints, writes local files. It sends nothing and
 * changes nothing in the game.
 */
public final class HollowsPatternsClient {
    /** Of the config folder. The same as when this was a mod of its own. */
    public static final String ID = "hollows-patterns";

    private static PatternController controller;
    private static BlockSelect select;
    private static MarkerRenderer renderer;

    private HollowsPatternsClient() {
    }

    /** Starts it. Called once. */
    public static PatternFeatures register(Menu menu, KeyMapping.Category category) {
        Path directory = FabricLoader.getInstance().getConfigDir().resolve(ID);
        controller = new PatternController(directory);
        select = new BlockSelect(controller, menu);
        renderer = new MarkerRenderer();
        controller.load();
        // Unbound by default. It keeps its old name, so that a key the player has set stays set.
        KeyMapping selectKey = KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key." + ID + ".select", InputConstants.UNKNOWN.getValue(), category));
        select.recording().createKeys(category);

        ClientTickEvents.START_CLIENT_TICK.register(select::startTick);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (selectKey.consumeClick()) {
                select.setOn(!select.isOn());
            }
            controller.tick(client);
        });
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(ID, "select"), (graphics, delta) -> select.drawHud(graphics));
        ClientChunkEvents.CHUNK_LOAD.register((level, chunk) -> controller.chunkLoaded(chunk.getPos()));
        ClientChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> controller.chunkUnloaded(chunk.getPos()));
        ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register((client, level) -> {
            controller.leaveWorld();
            select.leaveWorld();
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> controller.stop());
        LevelExtractionEvents.END_EXTRACTION.register(context -> renderer.render(Minecraft.getInstance(), context.camera().position(),
                controller.settings().enabled() && menu.waypointsShown() ? controller.markers() : List.of(), controller.settings().distance(),
                controller.settings().throughWalls(), select.highlight(),
                menu.waypointsShown() ? controller.orders() : List.of(), select.recording().steps()));
        return new PatternMenu(controller, select, new Sharing(controller, directory.resolve("shared")));
    }

    /** For the game test. */
    public static PatternController controller() {
        return controller;
    }

    /** For the game test. */
    public static BlockSelect select() {
        return select;
    }

    /** For the game test: how many blocks the last frame numbered. */
    public static int numbered() {
        return renderer.numbered();
    }

    /** For the game test: how many waypoints the last frame showed. */
    public static int drawn() {
        return renderer.drawn();
    }
}
