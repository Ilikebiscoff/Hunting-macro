package dev.hollows.debugdump;

import java.nio.file.Path;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The mod's only output besides files. {@code LocalPlayer.sendSystemMessage} adds a line to the player's own
 * chat HUD through the client's ChatListener; nothing goes over the network.
 */
final class LocalChat {
    private static final Logger LOGGER = LoggerFactory.getLogger(DebugDump.FOLDER);

    /** For the menu, which hides the chat. */
    private static String last = "";

    private LocalChat() {
    }

    static String last() {
        return last;
    }

    static void info(String message) {
        show(message, ChatFormatting.AQUA);
    }

    static void warn(String message) {
        show(message, ChatFormatting.YELLOW);
    }

    static void saved(Path path) {
        show("Saved " + path.toAbsolutePath(), ChatFormatting.GREEN);
    }

    static void error(String action, Throwable cause) {
        LOGGER.error("{} failed", action, cause);
        show(action + " failed: " + cause + " (see latest.log)", ChatFormatting.RED);
    }

    private static void show(String message, ChatFormatting color) {
        last = message;
        LOGGER.info(message);
        Minecraft client = Minecraft.getInstance();
        if (client.player != null) {
            client.player.sendSystemMessage(Component.literal("[Debug dump] " + message).withStyle(color));
        }
    }
}
