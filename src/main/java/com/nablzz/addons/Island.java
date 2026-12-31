package com.nablzz.addons;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Which SkyBlock island the player is on, read from the tab list ("Area: Galatea") or else the sidebar ("⏣ Gravel Mines"). */
public final class Island {
    private Island() {}

    /** The tab list line can be switched off: zones that say on which island they are. */
    private static final Map<String, String> ZONES = Map.ofEntries(
            Map.entry("gravel mines", "Spider's Den"),
            Map.entry("diamond reserve", "Deep Caverns"),
            Map.entry("glowing mushroom cave", "The Farming Islands"),
            Map.entry("jungle", "Crystal Hollows"),
            Map.entry("jungle temple", "Crystal Hollows"),
            Map.entry("mithril deposits", "Crystal Hollows"),
            Map.entry("mines of divan", "Crystal Hollows"),
            Map.entry("goblin holdout", "Crystal Hollows"),
            Map.entry("goblin queen's den", "Crystal Hollows"),
            Map.entry("precursor remnants", "Crystal Hollows"),
            Map.entry("lost precursor city", "Crystal Hollows"),
            Map.entry("magma fields", "Crystal Hollows"),
            Map.entry("khazad-dûm", "Crystal Hollows"),
            Map.entry("crystal nucleus", "Crystal Hollows"),
            Map.entry("fairy grotto", "Crystal Hollows"),
            Map.entry("dragon's lair", "Crystal Hollows"));

    private static String area = "", zone = "";
    private static long readAt;

    /** The island, or "" when it is not known. */
    public static String name() {
        read();
        return !area.isEmpty() ? area : ZONES.getOrDefault(key(zone), zone);
    }

    /** The zone in the sidebar ("Gravel Mines"), or "". */
    public static String zone() {
        read();
        return zone;
    }

    /** Whether the player is there; the text may be an island or a zone, or several with " / " between them. */
    public static boolean isHere(String island) {
        String here = key(name()), z = key(zone());
        for (String s : island.split("/")) {
            String k = key(s);
            if (!k.isEmpty() && (k.equals(here) || k.equals(z))) return true;
        }
        return false;
    }

    private static String key(String s) {
        s = s.replace('’', '\'').trim().toLowerCase(Locale.ROOT);
        return s.startsWith("the ") ? s.substring(4) : s;
    }

    private static void read() {
        long now = System.currentTimeMillis();
        if (now - readAt < 1000) return;
        readAt = now;
        area = "";
        zone = "";
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        for (PlayerInfo p : mc.player.connection.getListedOnlinePlayers()) {
            if (p.getTabListDisplayName() == null) continue;
            String s = clean(p.getTabListDisplayName().getString());
            if (s.startsWith("Area:")) {
                area = s.substring(5).trim();
                break;
            }
        }
        List<String> lines = sidebar(mc);
        if (lines == null) return;
        for (String l : lines) {
            int at = Math.max(l.indexOf('\u23E3'), l.indexOf('\u0444')); // the second one is the symbol of the Rift
            if (at >= 0) {
                zone = l.substring(at + 1).trim();
                break;
            }
        }
    }

    /** Without colour codes, invisible characters and the emoji Hypixel hides in sidebar lines. */
    private static String clean(String raw) {
        return raw.replaceAll("(?i)§[0-9A-Z]", "").replaceAll("[\\x{10000}-\\x{10FFFF}]", "")
                .replaceAll("[\\p{Cf}\\p{Cc}\\p{Co}\\p{Cn}\\p{Cs}]", "").trim();
    }

    /** Sidebar lines as plain text, or null if there is no sidebar. */
    public static List<String> sidebar(Minecraft mc) {
        if (mc.level == null) return null;
        Scoreboard sb = mc.level.getScoreboard();
        Objective obj = sb.getDisplayObjective(DisplaySlot.SIDEBAR);
        if (obj == null) return null;
        List<String> out = new ArrayList<>();
        for (PlayerScoreEntry e : sb.listPlayerScores(obj)) {
            if (e.isHidden()) continue;
            PlayerTeam team = sb.getPlayersTeam(e.owner());
            String line = team == null ? e.ownerName().getString()
                    : PlayerTeam.formatNameForTeam(team, e.ownerName()).getString();
            out.add(clean(line));
        }
        return out;
    }

    public static String sidebarTitle(Minecraft mc) {
        if (mc.level == null) return "";
        Objective obj = mc.level.getScoreboard().getDisplayObjective(DisplaySlot.SIDEBAR);
        return obj == null ? "" : clean(obj.getDisplayName().getString());
    }
}
