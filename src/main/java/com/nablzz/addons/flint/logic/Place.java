package com.nablzz.addons.flint.logic;

import java.util.List;
import java.util.Locale;

/** Where on Hypixel we are, from the sidebar and the tab list. */
public enum Place {
    /** No sidebar: Limbo, or still loading. */
    LIMBO,
    /** A Hypixel lobby or another game. */
    LOBBY,
    ISLAND, DEN, MINES,
    /** Some other SkyBlock island. */
    ELSEWHERE;

    public boolean inDen() {
        return this == DEN || this == MINES;
    }

    /** @param sidebar plain lines, or null without a sidebar; @param area the tab list's "Area:" value, or "" */
    public static Place of(String title, List<String> sidebar, String area) {
        if (sidebar == null) return LIMBO;
        if (!title.toUpperCase(Locale.ROOT).contains("SKYBLOCK")) return LOBBY;
        String a = area.toLowerCase(Locale.ROOT);
        String zone = "";
        for (String l : sidebar) if (l.contains("⏣") || l.contains("ф")) zone = l.toLowerCase(Locale.ROOT);
        if (zone.contains("gravel mines")) return MINES;
        if (a.contains("spider") || zone.contains("spider") || zone.contains("arachne")) return DEN;
        if (a.contains("private island") || zone.contains("your island")) return ISLAND;
        // the sidebar icon can change, so accept the names anywhere before giving up
        if (zone.isEmpty() && a.isEmpty()) {
            String all = String.join("\n", sidebar).toLowerCase(Locale.ROOT);
            if (all.contains("gravel mines")) return MINES;
            if (all.contains("spider's den")) return DEN;
            if (all.contains("your island")) return ISLAND;
        }
        return ELSEWHERE;
    }
}
