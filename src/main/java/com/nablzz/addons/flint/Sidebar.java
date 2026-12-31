package com.nablzz.addons.flint;

import com.nablzz.addons.flint.logic.Place;
import net.minecraft.client.Minecraft;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import java.util.ArrayList;
import java.util.List;

/** Reads the scoreboard on the right and the "Area:" line of the tab list. */
final class Sidebar {
    private Sidebar() {}

    static String plain(String s) {
        return s.replaceAll("§.", "").strip();
    }

    /** Lines as plain text, or null when there is no sidebar. */
    static List<String> lines(Minecraft mc) {
        if (mc.level == null) return null;
        Scoreboard sb = mc.level.getScoreboard();
        Objective obj = sb.getDisplayObjective(DisplaySlot.SIDEBAR);
        if (obj == null) return null;
        List<String> out = new ArrayList<>();
        for (PlayerScoreEntry e : sb.listPlayerScores(obj)) {
            if (e.isHidden()) continue;
            PlayerTeam team = sb.getPlayersTeam(e.owner());
            out.add(plain(team == null ? e.ownerName().getString() : PlayerTeam.formatNameForTeam(team, e.ownerName()).getString()));
        }
        return out;
    }

    static String title(Minecraft mc) {
        Objective obj = mc.level == null ? null : mc.level.getScoreboard().getDisplayObjective(DisplaySlot.SIDEBAR);
        return obj == null ? "" : plain(obj.getDisplayName().getString());
    }

    static String area(Minecraft mc) {
        if (mc.getConnection() == null) return "";
        for (var info : mc.getConnection().getOnlinePlayers()) {
            var name = info.getTabListDisplayName();
            if (name == null) continue;
            String s = plain(name.getString());
            if (s.startsWith("Area:")) return s.substring(5).strip();
        }
        return "";
    }

    static Place place(Minecraft mc) {
        return Place.of(title(mc), lines(mc), area(mc));
    }
}
