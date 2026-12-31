package com.nablzz.addons.safety;

import com.nablzz.addons.Feature;
import com.nablzz.addons.Features;
import com.nablzz.addons.Notify;
import com.nablzz.addons.Report;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;

import java.util.List;

/**
 * Joins the same server again after a plain lost connection and starts the macro that was running. Never after a kick,
 * a ban, another login, or leaving on purpose. One for all macros.
 */
final class Reconnect {
    private static final long SETTLE_MS = 5000, START_GAP_MS = 10_000;
    private static final int START_TRIES = 3;

    private ServerData server;
    private long nextTry, joinedAt, resumeAt;
    private int tries, starts;
    /** Id of the macro to start again, or null. */
    private String resume;
    /** Id of the macro that ran in the last tick, and at the moment the connection closed. */
    private volatile String lastRunning, atDisconnect;
    /** The current disconnect was already reported. */
    private boolean reported;
    private String status = "";

    void onJoin(Minecraft mc) {
        if (mc.getCurrentServer() != null) server = mc.getCurrentServer();
        joinedAt = System.currentTimeMillis();
        resumeAt = joinedAt + SETTLE_MS;
        nextTry = 0;
        reported = false;
    }

    /** Runs before the macros' own disconnect handlers, which may already stop them. */
    void onDisconnect() {
        atDisconnect = lastRunning;
    }

    /** The player took over (panic, stop everything, left on purpose). */
    void cancel() {
        resume = null;
        lastRunning = null;
        atDisconnect = null;
        status = "";
    }

    String status() {
        return status.isEmpty() ? "nothing to do" : status;
    }

    /** Every tick in a world. */
    void connected(Minecraft mc, long now, List<Feature> running) {
        lastRunning = running.isEmpty() ? null : running.get(0).id();
        atDisconnect = null;
        if (joinedAt != 0 && now - joinedAt > 60_000) tries = 0; // the connection holds
        if (resume == null) return;
        if (!running.isEmpty()) { // started by hand
            resume = null;
            status = "";
            return;
        }
        if (now < resumeAt) return;
        Feature f = Features.byId(resume);
        if (f != null) f.start(mc);
        if (f != null && f.isRunning()) {
            Notify.msg("Connected again - " + f.name() + " carries on.");
            resume = null;
            status = "";
        } else if (f == null || ++starts >= START_TRIES) {
            String name = f == null ? resume : f.name();
            resume = null;
            status = "";
            Safety.trigger(Safety.Event.MACRO_PROBLEM, name + " did not start again after reconnecting");
        } else {
            resumeAt = now + START_GAP_MS;
        }
    }

    /** Every tick while not in a world. */
    void offline(Minecraft mc, long now) {
        var open = mc.gui.screen();
        if (open instanceof TitleScreen || open instanceof JoinMultiplayerScreen) { // left on purpose
            PacketWatch.left();
            if (lastRunning != null || atDisconnect != null || resume != null) Features.stopAll(mc);
            cancel();
            reported = false;
            return;
        }
        if (!(open instanceof DisconnectedScreen screen)) return; // changing server, or connecting
        String why = screen.getNarrationMessage().getString().replaceAll("\\s+", " ").trim(); // title and reason
        Disconnect kind = Disconnect.of(why);
        if (!reported) {
            reported = true;
            String who = atDisconnect != null ? atDisconnect : lastRunning;
            PacketWatch.left();
            if (who == null) return;
            Safety.disconnected(who, why); // stops everything, which also cancels
            starts = 0;
            nextTry = 0;
            if (kind == Disconnect.LOST && Safety.reconnectEnabled() && server != null) resume = who;
            else Report.event("not reconnecting (" + kind + "): " + why);
        }
        if (resume == null) return;
        if (kind != Disconnect.LOST || !Safety.reconnectEnabled() || tries >= SafetySettings.reconnectTries) {
            Report.event("gave up reconnecting (" + kind + ", " + tries + " tries): " + why);
            resume = null;
            status = "gave up after " + tries + " tries";
            return;
        }
        if (nextTry == 0) nextTry = now + Disconnect.delayMs(tries);
        if (now < nextTry) {
            status = "trying again in " + (nextTry - now) / 1000 + " s";
            return;
        }
        tries++;
        nextTry = 0;
        status = "connecting (" + tries + "/" + SafetySettings.reconnectTries + ")";
        Report.event("reconnecting, try " + tries + " after: " + why);
        ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(server.ip), server, false, null);
    }
}
