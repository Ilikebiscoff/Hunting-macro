package com.nablzz.addons.mushroom;

import com.nablzz.addons.Features;
import com.nablzz.addons.safety.Safety;
import net.minecraft.client.Minecraft;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Zone recovery: brings the macro back to the cave.
 * <ul>
 *   <li>in Limbo -> /lobby, in a lobby -> /skyblock, elsewhere in SkyBlock -> /warp glowing, then waits
 *       until the sidebar shows the cave before resuming</li>
 *   <li>after dying -> /warp glowing</li>
 * </ul>
 * It only acts while the user wants the macro running (/glowing start until /glowing stop or a global stop).
 * Reconnecting after a lost connection is done for every macro by {@link com.nablzz.addons.safety.Safety}'s section.
 */
public class Failsafe {
    private static final long CMD_GAP_MS = 8000;
    private static final long RESUME_SETTLE_MS = 2000;
    private static final long WRONG_ZONE_CONFIRM_MS = 4000;
    private static final long NO_SIDEBAR_LIMBO_MS = 6000;
    private static final int MAX_CMD_TRIES = 6;

    /** Shown on the HUD instead of Running/Paused while the zone recovery is doing something. */
    public static volatile String status;

    public volatile boolean enabled = true;
    /** Sidebar text (any line, case-insensitive) that means "we're in the cave". */
    public volatile String zoneText = "glowing";
    private volatile boolean wanted;

    private final MacroController controller;
    private final Random rand = new Random();

    private long joinedAt;

    private long lastCmd, wrongSince, inZoneSince, noSidebarSince, nextResume, forceWarpAt;
    private int cmdTries;

    /** Players to avoid sharing a lobby with; checked on lobby swaps and before starting. */
    public final AvoidList avoid = com.nablzz.addons.AvoidPlayers.LIST; // one list for every macro
    private static final long JOIN_SCAN_DELAY_MS = 2500; // tab list fills in a moment after joining
    private static final int MAX_LOBBY_HOPS = 8;
    private long joinScanAt;
    private int lobbyHops;
    private boolean leavingLobby;

    public Failsafe(MacroController controller) {
        this.controller = controller;
    }

    /**
     * Looks for a listed player in the tab list. If one is here, stops the macro and leaves for a new lobby
     * (/lobby, then the normal zone recovery rejoins SkyBlock and warps back). Returns true if we are leaving.
     */
    private boolean leaveIfListed(Minecraft mc, long now) {
        String who = avoid.scan(mc);
        if (who == null) {
            lobbyHops = 0;
            leavingLobby = false;
            return false;
        }
        if (controller.isRunning()) controller.stop(mc);
        if (++lobbyHops > MAX_LOBBY_HOPS) {
            wanted = false;
            Safety.trigger(Safety.Event.MACRO_PROBLEM, "Glowing Mushrooms: " + who + " is in the lobby again after " + MAX_LOBBY_HOPS + " swaps");
            status = "Stopped: " + who + " keeps showing up";
            Chat.msg(who + " is in the lobby again after " + MAX_LOBBY_HOPS + " swaps - stopped.");
            return true;
        }
        leavingLobby = true;
        status = who + " is here - changing lobby";
        Chat.msg(who + " is in this lobby - changing lobby (" + lobbyHops + "/" + MAX_LOBBY_HOPS + ").");
        Safety.expectTeleport(15_000);
        mc.player.connection.sendCommand("lobby");
        lastCmd = now;
        return true;
    }

    public boolean wanted() {
        return wanted;
    }

    /** /glowing start */
    public void begin(Minecraft mc) {
        Features.starting("mushroom", mc); // only one macro at a time
        wanted = true;
        cmdTries = 0;
        status = null;
        lobbyHops = 0;
        if (enabled && mc.player != null && leaveIfListed(mc, System.currentTimeMillis())) return;
        if (!enabled || inZone(mc) || sidebar(mc) == null) {
            if (controller.start(mc)) Chat.msg("Started (" + (controller.pathMode ? "path" : "route") + " mode).");
            else wanted = enabled; // the zone recovery will keep trying once things are in order
        } else {
            Chat.msg("Not in the cave yet - heading there first.");
        }
    }

    /** /glowing stop, a global stop ({@link Features#stopAll}) or another macro starting: no recovery after this. */
    public void end(Minecraft mc) {
        wanted = false;
        forceWarpAt = 0;
        joinScanAt = 0;
        leavingLobby = false;
        status = null;
        controller.stop(mc);
    }

    // ---- events --------------------------------------------------------------------------------

    public void onJoin(Minecraft mc) {
        joinedAt = System.currentTimeMillis();
        noSidebarSince = 0;
        wrongSince = 0;
        inZoneSince = 0;
        cmdTries = 0;
        lastCmd = joinedAt; // give the server a moment before sending commands
        if (wanted && !avoid.isEmpty()) joinScanAt = joinedAt + JOIN_SCAN_DELAY_MS;
    }

    public void onDisconnect(Minecraft mc) {
        if (controller.isRunning()) controller.stop(mc);
        status = null;
    }

    public void onGameMessage(String text) {
        if (!wanted) return;
        String t = text.replaceAll("§.", "");
        if (t.contains("☠ You") || t.startsWith("You died")) forceWarpAt = System.currentTimeMillis() + 2500;
    }

    // ---- tick ----------------------------------------------------------------------------------

    public void tick(Minecraft mc) {
        if (!enabled || !wanted) return;
        long now = System.currentTimeMillis();

        if (mc.level == null || mc.player == null) return;

        if (joinScanAt != 0 && now >= joinScanAt) { // just swapped lobby: look at who is here
            joinScanAt = 0;
            if (leaveIfListed(mc, now)) return;
        }
        if (joinScanAt != 0 || leavingLobby && now - joinedAt < 20_000) {
            if (joinScanAt != 0) return; // wait for the scan before doing anything else
        }

        List<String> lines = sidebar(mc);
        if (lines == null) { // no sidebar: Limbo (or still loading)
            if (noSidebarSince == 0) noSidebarSince = now;
            if (now - noSidebarSince > NO_SIDEBAR_LIMBO_MS) {
                pause(mc, "In Limbo - going to lobby");
                command(mc, now, "lobby");
            }
            return;
        }
        noSidebarSince = 0;

        boolean skyblock = sidebarTitle(mc).toUpperCase(Locale.ROOT).contains("SKYBLOCK");
        boolean inZone = skyblock && matchesZone(lines);

        if (forceWarpAt != 0 && now >= forceWarpAt) { // died
            forceWarpAt = 0;
            pause(mc, "Died - warping back");
            lastCmd = 0;
            command(mc, now, "warp glowing");
            return;
        }

        if (inZone) {
            wrongSince = 0;
            cmdTries = 0;
            if (inZoneSince == 0) inZoneSince = now;
            if (!controller.isRunning() && now - inZoneSince > RESUME_SETTLE_MS && now >= nextResume) {
                nextResume = now + 30_000; // if start fails (e.g. no shears) don't spam
                status = null;
                if (controller.start(mc)) Chat.msg("In the cave - resuming.");
            }
            if (controller.isRunning()) status = null;
            return;
        }

        inZoneSince = 0;
        if (wrongSince == 0) wrongSince = now;
        if (now - wrongSince < WRONG_ZONE_CONFIRM_MS) return; // ignore brief blips (e.g. mid-warp)

        if (!skyblock) {
            pause(mc, "In a lobby - joining SkyBlock");
            command(mc, now, "skyblock");
        } else {
            pause(mc, "Wrong area - /warp glowing");
            command(mc, now, "warp glowing");
        }
    }

    private void pause(Minecraft mc, String why) {
        if (controller.isRunning()) {
            controller.stop(mc);
            Chat.msg(why + ".");
        }
        status = why;
    }

    /** Sends a command at most every 8-10 s; after 6 tries without success waits a minute. */
    private void command(Minecraft mc, long now, String cmd) {
        if (now - lastCmd < CMD_GAP_MS + rand.nextInt(2000)) return;
        if (cmdTries >= MAX_CMD_TRIES) {
            if (now - lastCmd < 60_000) {
                status = "Waiting before retrying /" + cmd;
                return;
            }
            cmdTries = 0;
        }
        cmdTries++;
        lastCmd = now;
        Safety.expectTeleport(15_000);
        mc.player.connection.sendCommand(cmd);
        status = "/" + cmd + " (" + cmdTries + "/" + MAX_CMD_TRIES + ")";
    }

    // ---- scoreboard --------------------------------------------------------------------------

    public boolean inZone(Minecraft mc) {
        List<String> lines = sidebar(mc);
        return lines != null && matchesZone(lines);
    }

    private boolean matchesZone(List<String> lines) {
        String z = zoneText.toLowerCase(Locale.ROOT);
        for (String l : lines) if (l.toLowerCase(Locale.ROOT).contains(z)) return true;
        return false;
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
            out.add(line.replaceAll("§.", "").trim());
        }
        return out;
    }

    public static String sidebarTitle(Minecraft mc) {
        if (mc.level == null) return "";
        Objective obj = mc.level.getScoreboard().getDisplayObjective(DisplaySlot.SIDEBAR);
        return obj == null ? "" : obj.getDisplayName().getString().replaceAll("§.", "");
    }
}
