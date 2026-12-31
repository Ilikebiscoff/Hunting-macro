package dev.hollows.patterns;

import dev.hollowswaypoints.feature.Outcome;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Adds a line to the player's own chat HUD through the client's ChatListener. Nothing goes over the network. */
final class LocalChat {
    private LocalChat() {
    }

    static void info(String message) {
        show(message, ChatFormatting.AQUA);
    }

    static void warn(String message) {
        show(message, ChatFormatting.YELLOW);
    }

    static void show(Outcome outcome) {
        show(outcome.text(), outcome.good() ? ChatFormatting.AQUA : ChatFormatting.YELLOW);
    }

    private static void show(String message, ChatFormatting color) {
        Minecraft client = Minecraft.getInstance();
        if (client.player != null) {
            client.player.sendSystemMessage(Component.literal("[Waypoints] " + message).withStyle(color));
        }
    }
}
