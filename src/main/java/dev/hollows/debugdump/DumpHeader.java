package dev.hollows.debugdump;

import dev.hollows.debugdump.util.TextUtil;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;

/** Context stored at the top of every file. */
record DumpHeader(Map<String, Object> values) {
    static DumpHeader capture(Minecraft client) {
        LocalPlayer player = client.player;
        ServerData server = client.getCurrentServer();
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("written", OffsetDateTime.now().toString());
        values.put("mod", version("nablzzaddons"));
        values.put("minecraft", version("minecraft"));
        values.put("server", server == null ? "(singleplayer)" : server.ip);
        values.put("lobby", ScoreboardReader.lobby(client).orElse("(not visible)"));
        values.put("area", ScoreboardReader.area(client).orElse("(not visible)"));
        values.put("dimension", client.level.dimension().identifier().toString());
        values.put("gameTime", client.level.getGameTime());
        values.put("playerPosition", TextUtil.fmt("%.3f %.3f %.3f", player.getX(), player.getY(), player.getZ()));
        values.put("playerChunk", player.chunkPosition().x() + " " + player.chunkPosition().z());
        return new DumpHeader(values);
    }

    /** One "# key: value" line per entry, usable at the top of text and CSV files. */
    String comments() {
        return values.entrySet().stream().map(e -> "# " + e.getKey() + ": " + e.getValue() + "\n")
                .collect(Collectors.joining());
    }

    private static String version(String modId) {
        return FabricLoader.getInstance().getModContainer(modId)
                .map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("?");
    }
}
