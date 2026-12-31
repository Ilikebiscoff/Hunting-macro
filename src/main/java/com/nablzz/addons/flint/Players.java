package com.nablzz.addons.flint;

import com.nablzz.addons.AvoidPlayers;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Other real players: how many are in the mines, and whether somebody of the avoid list is in the lobby. */
final class Players {
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{2,16}");

    /** People out of sight still count this long: they are most likely just round the corner. */
    private static final long REMEMBER_MS = 45_000;

    /** Somebody in the mines and when they were last seen there. */
    record Sighting(Vec3 pos, long at) {}

    private final Map<String, Sighting> inMines = new HashMap<>();
    private long now;

    void reset() {
        inMines.clear();
    }

    /** In the tunnels, not walking on the hill above them. */
    private static boolean underground(Minecraft mc, AbstractClientPlayer o) {
        return mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, o.getBlockX(), o.getBlockZ()) > o.getY() + 2;
    }

    /** NPCs use version 2 ids and are not in the tab list. */
    private static boolean real(Minecraft mc, AbstractClientPlayer o) {
        return o.getUUID().version() != 2 && NAME.matcher(o.getGameProfile().name()).matches()
                && mc.getConnection().getPlayerInfo(o.getUUID()) != null;
    }

    void tick(Minecraft mc, LocalPlayer p, long now) {
        this.now = now;
        for (AbstractClientPlayer o : mc.level.players()) {
            if (o == p || !real(mc, o)) continue;
            String name = o.getGameProfile().name();
            if (Config.inMines(o.getX(), o.getY(), o.getZ()) && underground(mc, o)) inMines.put(name, new Sighting(o.position(), now));
            else inMines.remove(name); // seen somewhere else
        }
        Set<String> online = new HashSet<>();
        for (var info : mc.getConnection().getOnlinePlayers()) online.add(info.getProfile().name());
        inMines.entrySet().removeIf(e -> now - e.getValue().at > REMEMBER_MS || !online.contains(e.getKey()));
    }

    /** People in the mines, seen now or a moment ago. */
    int inMines() {
        return inMines.size();
    }

    /** Where the nearest person was who is counted but not in sight, or null when all of them are. */
    Vec3 unsure(LocalPlayer p) {
        Vec3 best = null;
        for (Sighting s : inMines.values())
            if (now - s.at > 500 && (best == null || s.pos.distanceToSqr(p.position()) < best.distanceToSqr(p.position()))) best = s.pos;
        return best;
    }

    /** We are where these people were and they are not: stop counting them. */
    void notThere(Vec3 around, double radius) {
        inMines.values().removeIf(s -> now - s.at > 500 && s.pos.distanceTo(around) < radius);
    }

    /** Stop counting everyone who is not in sight. */
    void onlySeen() {
        inMines.values().removeIf(s -> now - s.at > 500);
    }

    /** The first player of the avoid list in the tab list, or null. */
    static String listed(Minecraft mc) {
        if (!Config.blacklistOn || !AvoidPlayers.enabled || AvoidPlayers.LIST.isEmpty() || mc.getConnection() == null || mc.player == null) return null;
        Set<String> names = new HashSet<>(AvoidPlayers.LIST.list()); // lower case
        names.remove(mc.player.getGameProfile().name().toLowerCase(Locale.ROOT));
        for (var info : mc.getConnection().getOnlinePlayers()) {
            String n = info.getProfile().name();
            if (names.contains(n.toLowerCase(Locale.ROOT))) return n;
            // SkyBlock lists players as "[123] Name" in fake entries
            var shown = info.getTabListDisplayName();
            if (shown == null) continue;
            for (String word : Sidebar.plain(shown.getString()).split("\\s+"))
                if (names.contains(word.toLowerCase(Locale.ROOT))) return word;
        }
        return null;
    }
}
