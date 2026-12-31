package dev.hollows.debugdump;

import dev.hollows.debugdump.util.TextUtil;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

/** Reads the sidebar and tab list that the client already holds. */
final class ScoreboardReader {
    private static final Comparator<PlayerScoreEntry> DISPLAY_ORDER = Comparator.comparingInt(PlayerScoreEntry::value)
            .reversed().thenComparing(PlayerScoreEntry::owner, String.CASE_INSENSITIVE_ORDER);
    private static final int MAX_LINES = 15;

    record Line(int score, String raw, String clean) {
    }

    private ScoreboardReader() {
    }

    static Optional<Component> title(Minecraft client) {
        return Optional.ofNullable(client.level.getScoreboard().getDisplayObjective(DisplaySlot.SIDEBAR))
                .map(Objective::getDisplayName);
    }

    static List<Line> sidebar(Minecraft client) {
        Scoreboard scoreboard = client.level.getScoreboard();
        Objective objective = scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR);
        if (objective == null) {
            return List.of();
        }
        return scoreboard.listPlayerScores(objective).stream()
                .filter(entry -> !entry.isHidden())
                .sorted(DISPLAY_ORDER)
                .limit(MAX_LINES)
                .map(entry -> {
                    PlayerTeam team = scoreboard.getPlayersTeam(entry.owner());
                    String raw = PlayerTeam.formatNameForTeam(team, entry.ownerName()).getString();
                    return new Line(entry.value(), raw, TextUtil.stripSidebar(raw));
                })
                .toList();
    }

    /** Custom tab-list entries; Hypixel uses fake players here for "Area:", "Server:" and similar lines. */
    static List<String> tabEntries(Minecraft client) {
        return client.player.connection.getListedOnlinePlayers().stream()
                .sorted(Comparator.comparingInt(PlayerInfo::getTabListOrder).reversed()
                        .thenComparing(info -> info.getProfile().name()))
                .map(PlayerInfo::getTabListDisplayName)
                .filter(name -> name != null)
                .map(name -> TextUtil.strip(name.getString()))
                .filter(name -> !name.isEmpty())
                .toList();
    }

    static List<String> tabHeader(Minecraft client) {
        return lines(client.gui.hud.getTabList().header);
    }

    static List<String> tabFooter(Minecraft client) {
        return lines(client.gui.hud.getTabList().footer);
    }

    static Optional<String> area(Minecraft client) {
        return TextUtil.findArea(cleanSidebar(client));
    }

    static Optional<String> lobby(Minecraft client) {
        List<String> candidates = new ArrayList<>(cleanSidebar(client));
        tabEntries(client).stream().filter(line -> line.startsWith("Server:")).forEach(candidates::add);
        return TextUtil.findLobby(candidates);
    }

    private static List<String> cleanSidebar(Minecraft client) {
        return sidebar(client).stream().map(Line::clean).toList();
    }

    private static List<String> lines(Component component) {
        return component == null ? List.of() : component.getString().lines().map(TextUtil::strip).toList();
    }
}
