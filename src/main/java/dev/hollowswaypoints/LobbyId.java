package dev.hollowswaypoints;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

final class LobbyId {
    private static final Pattern LINE = Pattern.compile("^\\d\\d/\\d\\d/\\d\\d\\s+([mM]\\w+)");

    private LobbyId() {
    }

    static String read(ClientLevel level) {
        Scoreboard scoreboard = level.getScoreboard();
        Objective sidebar = scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR);
        if (sidebar == null) {
            return null;
        } else {
            for (PlayerScoreEntry entry : scoreboard.listPlayerScores(sidebar)) {
                PlayerTeam team = scoreboard.getPlayersTeam(entry.owner());
                String id = parse(PlayerTeam.formatNameForTeam(team, Component.literal(entry.owner())).getString());
                if (id != null) {
                    return id;
                }
            }

            return null;
        }
    }

    static String parse(String line) {
        String clean = line.replaceAll("§.", "").replaceAll("[^\\x20-\\x7e]", "").strip();
        Matcher matcher = LINE.matcher(clean);
        return matcher.find() ? matcher.group(1) : null;
    }
}
