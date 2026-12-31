package dev.hollows.patterns;

import dev.hollows.patterns.core.SidebarText;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

/** What the sidebar and tab list, as already held by the client, say about where the player is. */
record Sidebar(List<String> gateLines, String area, Optional<String> lobby) {
    static final Sidebar EMPTY = new Sidebar(List.of(), "", Optional.empty());

    static Sidebar read(Minecraft client) {
        List<String> sidebar = sidebarLines(client.level.getScoreboard());
        List<String> tab = client.player.connection.getListedOnlinePlayers().stream()
                .map(PlayerInfo::getTabListDisplayName).filter(Objects::nonNull)
                .map(name -> SidebarText.clean(name.getString())).toList();
        List<String> gateLines = SidebarText.gateLines(sidebar, tab);
        String area = SidebarText.area(sidebar).orElse(gateLines.size() == 1 ? gateLines.getFirst() : "");
        return new Sidebar(gateLines, area, SidebarText.lobby(sidebar, tab));
    }

    private static List<String> sidebarLines(Scoreboard scoreboard) {
        Objective objective = scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR);
        if (objective == null) {
            return List.of();
        }
        return scoreboard.listPlayerScores(objective).stream()
                .filter(entry -> !entry.isHidden())
                .sorted(Comparator.comparingInt(PlayerScoreEntry::value).reversed())
                .map(entry -> {
                    PlayerTeam team = scoreboard.getPlayersTeam(entry.owner());
                    return SidebarText.clean(PlayerTeam.formatNameForTeam(team, entry.ownerName()).getString());
                })
                .toList();
    }
}
