package dev.hollows.debugdump;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;

/**
 * Read-only dumps of what the client knows, for calibrating the mod. Reads client state and writes local files; sends
 * nothing and changes nothing in the game. The menu's Advanced section is the only way in, besides an unbound key.
 */
public final class DebugDump {
    /** In the config folder. The same as when this was a mod of its own. */
    public static final String FOLDER = "hollows-debug-dump";
    public static final int DEFAULT_BLOCK_RADIUS = BlockScan.DEFAULT_RADIUS;
    public static final int MAX_BLOCK_RADIUS = BlockScan.MAX_RADIUS;

    private final DumpController dumps = new DumpController();

    /** Starts listening and adds the key, which keeps its old name so that a key the player has set stays set. */
    public static DebugDump register(KeyMapping.Category category) {
        DebugDump debug = new DebugDump();
        KeyMapping dumpAll = KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.hollows-debug-dump.all", InputConstants.UNKNOWN.getValue(), category));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (dumpAll.consumeClick()) {
                debug.all();
            }
            debug.dumps.tick(client);
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> debug.dumps.shutdown());
        return debug;
    }

    public void all() {
        dumps.all();
    }

    /** @param radius 0 for every loaded entity */
    public void entities(int radius) {
        dumps.entities(radius == 0 ? null : radius);
    }

    public void chunks() {
        dumps.chunks();
    }

    public void blocks(int radius) {
        dumps.blocks(radius);
    }

    public void scoreboard() {
        dumps.scoreboard();
    }

    public boolean isTracking() {
        return dumps.isTracking();
    }

    public void setTracking(boolean on) {
        if (on) {
            dumps.trackStart();
        } else {
            dumps.trackStop();
        }
    }

    /** What the last dump said, or empty. */
    public String lastMessage() {
        return LocalChat.last();
    }
}
