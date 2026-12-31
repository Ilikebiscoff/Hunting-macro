package com.nablzz.addons.flint;

import com.nablzz.addons.Features;
import com.nablzz.addons.flint.logic.LobbyRules;
import com.nablzz.addons.flint.logic.Place;
import com.nablzz.addons.flint.logic.Spread;
import com.nablzz.addons.flint.path.Point;
import com.nablzz.addons.flint.path.Pos;
import com.nablzz.addons.flint.path.Steering;
import com.nablzz.addons.movement.Mover;
import com.nablzz.addons.safety.Safety;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The macro itself. Every tick it looks at where we are and does the next sensible thing: get to the mines, mine there,
 * or leave the lobby. Dying, server restarts, Limbo and lobby swaps need no special handling: they only change where we are.
 */
public final class Macro {
    public static final Macro INSTANCE = new Macro();

    private static final long COMMAND_GAP_MS = 5000, ARRIVE_MS = 15_000, SETTLE_MS = 1500, COUNT_MS = 2500;
    private static final int MAX_COMMAND_TRIES = 6;
    private static final Pattern NO_WARP = Pattern.compile("(?i)(haven't unlocked|not unlocked|don't have access|must unlock|need .*scroll).*");
    private static final Pattern RESTART = Pattern.compile("(?i)(server (is )?(closing|restarting)|will restart (in|soon)|evacuating|being closed).*");

    final Aim aim = new Aim();
    final Miner miner = new Miner(aim);
    final Walk walk = new Walk(aim);
    final WorldView world = new WorldView();
    final Players players = new Players();
    final StatReader stats = new StatReader();
    final SpeedBoost boost = new SpeedBoost();
    final Route route = new Route();
    private final LobbyRules rules = new LobbyRules();
    final Mover mover = new Mover(FlintFeature.ID);

    private boolean running;
    private String status = "Stopped";
    private long startedAt, ranMs;

    // where we are
    private Place place = Place.LIMBO;
    private long placeSince;
    private ClientLevel level;

    // commands
    private long lastCommand;
    private String lastSent = "";
    private int tries;

    // lobby
    private long shovelSeen;
    private boolean leaving, statsDone;
    private long lastSwap, minesSince, noGravelSince;
    private int swapsInARow, dryLobbies, blocksAtJoin;
    int swaps;
    private final List<String> left = new ArrayList<>();
    private int gravel = -1;
    private long nextCount;

    // moving
    /** The mover has the camera, the hotbar and the keys. */
    private boolean hopping;
    int hops;
    private Vec3 anchor;
    private long anchorAt;
    private int stuckInARow, travelFails;
    private long travelBestAt;
    private double travelBest;
    private final Map<Pos, Long> haunts = new HashMap<>();
    private Point roamTo;
    /** When we started to look whether the people counted in the mines are really there; 0 = not looking. */
    private long checkSince;
    private String lookedFor = "nobody yet";

    /** Flint mined, estimated from the blocks that went and the Mining Fortune. */
    private double flint;
    private int blocksCounted;

    // respawns, for the dev report
    private final Map<Pos, Long> mined = new HashMap<>();
    private String respawn = "none seen";

    private Macro() {}

    // ---- on and off ----------------------------------------------------------------------------------------

    public boolean running() {
        return running;
    }

    public void toggle() {
        if (running) stop(null);
        else start();
    }

    public void start() {
        Minecraft mc = Minecraft.getInstance();
        if (running || mc.player == null) return;
        Features.starting(FlintFeature.ID, mc);
        running = true;
        startedAt = Time.millis();
        status = "Starting";
        statsDone = !Config.readStats;
        leaving = false;
        tries = swapsInARow = dryLobbies = stuckInARow = travelFails = 0;
        lastSwap = 0;
        place = Place.LIMBO;
        placeSince = startedAt;
        boost.reset();
        mover.reset();
        newLobby();
        Chat.msg("Started. " + (Config.stayInLobby ? "Staying in this lobby." : "Swapping lobbies when they run low."));
    }

    /** Stops; with a reason it is a problem, which goes to the safety section. */
    public void stop(String reason) {
        if (!running) return;
        Minecraft mc = Minecraft.getInstance();
        running = false;
        ranMs += Time.millis() - startedAt;
        cancelHop(mc);
        Keys.releaseAll(mc);
        aim.release();
        stats.cancel();
        status = reason == null ? "Stopped" : "Stopped: " + reason;
        Chat.msg(status + ".");
        if (reason != null) Safety.trigger(Safety.Event.MACRO_PROBLEM, "Flint: " + reason);
    }

    /** Reads the stats once, also while the macro is off. */
    void readStats() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || stats.running()) return;
        int s = Items.shovel(mc.player);
        if (s >= 0) Keys.slot(mc, s);
        stats.start(mc, Time.millis());
    }

    /** Forget everything that belongs to the lobby we were in. */
    private void newLobby() {
        miner.reset();
        walk.reset();
        cancelHop(Minecraft.getInstance());
        aim.release();
        players.reset();
        rules.reset();
        world.clear();
        gravel = -1;
        minesSince = noGravelSince = 0;
        blocksAtJoin = miner.blocks;
        anchor = null;
        roamTo = null;
        checkSince = 0;
        mined.clear();
        startTrip();
    }

    private void startTrip() {
        travelBest = Double.MAX_VALUE;
        travelBestAt = Time.millis();
        route.startTrail();
    }

    // ---- events ----------------------------------------------------------------------------------------------

    public void frame(Minecraft mc) {
        if (running && mc.player != null && mc.gui.screen() == null) aim.frame(mc.player);
    }

    public void onChat(String raw) {
        String t = Sidebar.plain(raw);
        if (!running) return;
        if (NO_WARP.matcher(t).lookingAt() && Time.millis() - lastCommand < 4000) {
            stop("the game says \"" + t + "\". /" + lastSent + " is needed");
        } else if (RESTART.matcher(t).find() && !t.contains(":") && place.inDen()) {
            leave("the server is closing", true);
        } else if (t.startsWith("☠ You") || t.startsWith("You died")) {
            Chat.log("died: " + t);
            miner.reset();
            walk.reset();
            minesSince = 0;
            startTrip();
        }
    }

    // ---- tick --------------------------------------------------------------------------------------------------

    public void tick(Minecraft mc) {
        LocalPlayer p = mc.player;
        long now = Time.millis();
        if (p == null || mc.level == null) {
            if (running) status = "Connecting"; // a lost connection is handled by the safety section
            return;
        }
        if (route.recording()) route.step(at(p));
        if (!running) {
            stats.tick(mc, now);
            return;
        }
        if (mc.level != level) {
            level = mc.level;
            newLobby();
        }
        world.tick(mc.level, p.blockPosition());

        if (stats.running()) {
            status = "Reading stats";
            idle(mc);
            stats.tick(mc, now);
            return;
        }
        if (mc.gui.screen() != null) {
            status = "Paused (a screen is open)";
            idle(mc);
            return;
        }
        if (!mc.mouseHandler.isMouseGrabbed()) {
            status = "Paused (click into the game)"; // without focus the game ignores the attack key
            idle(mc);
            return;
        }

        Place at = Sidebar.place(mc);
        if (at != place) {
            Chat.log("now at " + at);
            // moving between the mines and the rest of the island is the same place for everything that waits
            if (at.inDen() != place.inDen() || !at.inDen()) placeSince = now;
            place = at;
        }
        if (now - placeSince < SETTLE_MS) {
            status = "Arriving";
            idle(mc);
            return;
        }
        if (place.inDen() && !(leaving && lastSent.equals("is"))) {
            tries = 0;
            inDen(mc, p, now);
        } else {
            idle(mc);
            if (!place.inDen()) leaving = false;
            else if (now - lastCommand > ARRIVE_MS) leaving = false; // /is did nothing
            switch (place) {
                case LIMBO -> {
                    if (now - placeSince > 6000) command(mc, "lobby", now);
                    else status = "Loading";
                }
                case LOBBY -> command(mc, "skyblock", now);
                default -> command(mc, "warp spider", now);
            }
        }
    }

    private static Point at(LocalPlayer p) {
        return new Point(p.getX(), p.getY(), p.getZ());
    }

    private void idle(Minecraft mc) {
        cancelHop(mc);
        Keys.releaseAll(mc);
        aim.release();
        miner.stop(mc);
        anchor = null;
    }

    private void cancelHop(Minecraft mc) {
        if (hopping) mover.cancel(mc);
        hopping = false;
    }

    /**
     * Teleports along the way still to be walked when the movement setting allows it.
     *
     * @param more points after the end of the planned path that are known to be a way, or none
     * @return true while the mover is at work: then nothing else may touch the camera, the hotbar or a key
     */
    private boolean hop(Minecraft mc, LocalPlayer p, WorldView.Grid g, List<Point> more) {
        List<Vec3> ahead = walk.ahead(p);
        if (!ahead.isEmpty()) for (Point q : more) ahead.add(Walk.vec(q));
        if (ahead.isEmpty() && !hopping) return false;
        Mover.Result r = mover.tick(mc, p, ahead, b -> !g.hazard(b.getX(), b.getY(), b.getZ()) && !g.hazard(b.getX(), b.getY() - 1, b.getZ()));
        hopping = r == Mover.Result.BUSY;
        if (r == Mover.Result.WALK) return false;
        aim.release();
        anchor = null;
        if (r == Mover.Result.MOVED) {
            hops++;
            route.teleported();
            walk.reset();
        }
        String s = mover.status();
        status = s.isEmpty() ? "Teleporting" : s;
        return true;
    }

    /** Sends a command that takes us somewhere, not too often, and gives up after a few tries that change nothing. */
    private void command(Minecraft mc, String cmd, long now) {
        if (now - lastCommand < COMMAND_GAP_MS + (long) tries * 2000) return;
        if (tries >= MAX_COMMAND_TRIES) {
            stop("/" + cmd + " did not work " + tries + " times");
            return;
        }
        tries++;
        send(mc, cmd, now);
        status = "/" + cmd + (tries > 1 ? " (try " + tries + ")" : "");
    }

    private void send(Minecraft mc, String cmd, long now) {
        lastCommand = now;
        lastSent = cmd;
        Safety.expectTeleport(ARRIVE_MS);
        mc.player.connection.sendCommand(cmd);
        Chat.log("/" + cmd);
    }

    // ---- on the Spider's Den island ------------------------------------------------------------------------------

    private void inDen(Minecraft mc, LocalPlayer p, long now) {
        if (Items.shovel(p) >= 0) {
            shovelSeen = now;
        } else if (now - Math.max(shovelSeen, placeSince) < 6000) {
            status = "Looking for the shovel"; // the inventory can come late after a warp
            idle(mc);
            return;
        } else {
            stop("no " + (Config.anyTool ? "shovel" : "Flint Shovel") + " in your hotbar");
            return;
        }
        String listed = Players.listed(mc);
        if (listed != null && tryLeave(new LobbyRules.Leave(LobbyRules.Reason.AVOIDED, listed + " is in this lobby"), now)) return;
        if (!statsDone) {
            Keys.releaseAll(mc);
            if (holdShovel(mc, p)) {
                statsDone = true;
                stats.start(mc, now);
            }
            return;
        }
        WorldView.Grid g = world.grid();
        if (now >= nextCount) {
            nextCount = now + 500;
            gravel = g.countGravel();
            watchRespawns(g, now);
        }
        players.tick(mc, p, now);
        if (place == Place.MINES) growMines(p.blockPosition());
        boolean inMines = place == Place.MINES || at(p).distance(entrance()) < 6;
        if (minesSince == 0 && !inMines) {
            travel(mc, p, g, now);
            return;
        }
        if (minesSince == 0) {
            minesSince = now;
            noGravelSince = now;
            travelFails = 0;
            route.arrived();
            walk.reset();
            Chat.log("in the mines after " + (now - placeSince) / 1000 + " s, " + gravel + " gravel loaded, " + players.inMines() + " players");
        }
        boolean counted = world.ready() && now - minesSince > COUNT_MS;
        LobbyRules.Leave why = rules.check(new LobbyRules.Settings(Config.stayInLobby, Config.minFlintOn, Config.minFlint, Config.maxPlayersOn,
                Config.maxPlayers, Config.blacklistOn),
                new LobbyRules.Seen(counted ? flintLeft(p) : -1, players.inMines(), listed), now);
        if (Config.checkPeople && (checkSince != 0 || why != null && why.reason() == LobbyRules.Reason.PLAYERS
                && now >= lastSwap + Config.swapCooldown * 1000L)
                && (why == null || why.reason() == LobbyRules.Reason.PLAYERS) && lookForPeople(mc, p, g, now)) return;
        if (why != null && tryLeave(why, now)) return;
        work(mc, p, g, now);
    }

    /**
     * Before leaving because of other people: walk to where the ones were who are out of sight and see if they are still
     * there. Returns true while looking.
     */
    private boolean lookForPeople(Minecraft mc, LocalPlayer p, WorldView.Grid g, long now) {
        if (checkSince == 0) {
            checkSince = now;
            lookedFor = players.inMines() + " counted";
        }
        Vec3 to = players.unsure(p);
        if (to != null && to.distanceTo(p.position()) < 6) {
            players.notThere(p.position(), 6);
            to = players.unsure(p);
        }
        boolean late = now - checkSince > Config.checkSeconds * 1000L;
        if (late) players.onlySeen();
        if (late || to == null || !Config.maxPlayersOn || players.inMines() <= Config.maxPlayers) {
            lookedFor += ", " + players.inMines() + " really there after " + (now - checkSince) / 1000 + " s";
            Chat.log("looked for people in the mines: " + lookedFor);
            checkSince = 0;
            walk.reset();
            if (players.inMines() <= Config.maxPlayers) rules.reset();
            return players.inMines() <= Config.maxPlayers;
        }
        status = "Checking the mines for people";
        miner.stop(mc);
        noGravelSince = now;
        List<Point> others = Walk.obstacles(mc, p);
        walk.go(p, g, new Point(to.x, to.y, to.z), others, now);
        getThere(mc, p, g, others, List.of(), 1, now);
        return true;
    }

    String lookedFor() {
        return lookedFor;
    }

    /** The sidebar knows better than our box where the mines are. */
    private static void growMines(BlockPos b) {
        if (Config.inMines(b.getX(), b.getY(), b.getZ()) || at(b).distance(entrance()) > 150) return;
        Config.minX = Math.min(Config.minX, b.getX() - 5);
        Config.maxX = Math.max(Config.maxX, b.getX() + 5);
        Config.minY = Math.min(Config.minY, b.getY() - 5);
        Config.maxY = Math.max(Config.maxY, b.getY() + 8);
        Config.minZ = Math.min(Config.minZ, b.getZ() - 5);
        Config.maxZ = Math.max(Config.maxZ, b.getZ() + 5);
        Chat.log("the mines reach further than known, now up to " + b.toShortString());
        Config.save();
    }

    private static Point at(BlockPos b) {
        return new Point(b.getX() + 0.5, b.getY(), b.getZ() + 0.5);
    }

    static Point entrance() {
        return new Point(Config.entranceX, Config.entranceY, Config.entranceZ);
    }

    private static boolean holdShovel(Minecraft mc, LocalPlayer p) {
        int s = Items.shovel(p);
        if (p.getInventory().getSelectedSlot() == s) return true;
        Keys.slot(mc, s);
        return false;
    }

    private void travel(Minecraft mc, LocalPlayer p, WorldView.Grid g, long now) {
        if (!Config.autoTravel && (!Config.useRoute || route.size() == 0)) {
            stop("walk to the mines yourself, or switch on finding the way");
            return;
        }
        Point me = at(p), end = entrance();
        route.step(me);
        double left = me.distance(end);
        if (left < travelBest - 2) {
            travelBest = left;
            travelBestAt = now;
        }
        status = "Walking to the mines (" + (int) left + " blocks)";
        // a way around can lead away from the goal for a while, so only a long time without progress counts
        if (now - travelBestAt > 45_000) {
            if (++travelFails >= 3) {
                stop("no way to the mines found. Record the way once in /flint (Movement)");
                return;
            }
            Chat.log("no progress on the way to the mines, trying again");
            send(mc, "warp spider", now);
            startTrip();
            walk.reset();
            placeSince = now;
            return;
        }
        Point next = Config.useRoute ? route.ahead(me) : null;
        List<Point> others = Walk.obstacles(mc, p);
        walk.go(p, g, next != null ? next : end, others, now);
        getThere(mc, p, g, others, next != null ? route.after(me) : List.of(), 1, now);
    }

    /** One tick on the way somewhere, with nothing to mine: teleports, or uses the sword and walks. */
    private Steering.Status getThere(Minecraft mc, LocalPlayer p, WorldView.Grid g, List<Point> others, List<Point> more, double limit, long now) {
        boolean sword = !hopping && boost.tick(mc, p, true, now);
        if (!sword) {
            if (hop(mc, p, g, more)) return Steering.Status.MOVING;
            holdShovel(mc, p);
        }
        return move(mc, p, g, others, true, limit, now);
    }

    private void work(Minecraft mc, LocalPlayer p, WorldView.Grid g, long now) {
        List<Point> others = Walk.obstacles(mc, p);
        walk.mine(p, g, others, now);
        if (hopping && hop(mc, p, g, List.of())) return; // it finishes what it began before we look at gravel again
        boolean arrived = walk.stand() != null && at(p).distance(new Point(walk.stand().feet().x() + 0.5, walk.stand().feet().y(), walk.stand().feet().z() + 0.5)) < 0.9;

        boolean sword = boost.tick(mc, p, !miner.busy() && !arrived, now);
        boolean digging = false;
        if (!sword && holdShovel(mc, p)) {
            if (Config.mineWhileWalking || arrived || walk.stand() == null) digging = miner.tick(mc, p, g, now);
            else miner.stop(mc);
        }
        countFlint(p);
        if (digging) {
            noGravelSince = now;
            Pos t = miner.target();
            if (t != null) {
                haunts.put(new Pos(t.x() >> 3, t.y() >> 3, t.z() >> 3), now);
                mined.put(t, now);
            }
        }
        if (miner.blocks - blocksAtJoin > 60) {
            swapsInARow = dryLobbies = 0;
            stuckInARow = 0;
        }

        if (walk.stand() == null && !walk.gravelReachable() && !digging) {
            roam(mc, p, g, others, now);
            return;
        }
        roamTo = null;
        // only on the way to gravel, never from a place where there is some to mine
        if (!digging && !sword && !arrived && walk.stand() != null && hop(mc, p, g, List.of())) return;
        // blocks to mine from here before moving on, counting what the spread takes along
        double left = miner.inReach() / Spread.blocksPerBreak(Config.spread);
        double limit = !digging ? 1 : left > 9 ? 0 : left > 4 ? 0.35 : left > 1.5 ? 0.6 : 0.85;
        status = digging ? (limit == 0 ? "Mining" : "Mining and walking") : "Walking to gravel";
        move(mc, p, g, others, !digging, limit, now);
    }

    /** No gravel can be reached: walk around the places where there was some, until it is back or time is up. */
    private void roam(Minecraft mc, LocalPlayer p, WorldView.Grid g, List<Point> others, long now) {
        if (Config.noGravelOn && !Config.stayInLobby && now - noGravelSince > Config.noGravelSeconds * 1000L) {
            if (++dryLobbies >= 3) stop("no gravel found in " + dryLobbies + " lobbies");
            else leave("no gravel mined for " + Config.noGravelSeconds + " s", false);
            return;
        }
        if (!Config.roam) {
            status = "Waiting for gravel";
            Keys.releaseAll(mc);
            aim.release();
            return;
        }
        if (roamTo == null || at(p).distance(roamTo) < 4 || walk.goalComplete() && walk.path() == null) roamTo = nextHaunt(p);
        status = "Looking for gravel";
        walk.go(p, g, roamTo, others, now);
        Steering.Status s = getThere(mc, p, g, others, List.of(), 0.8, now);
        if (s == Steering.Status.ARRIVED) roamTo = null;
        if (!hopping && now % 3000 < 50) walk.reset(); // look for gravel again
    }

    /** The place mined longest ago, so a round through the mines comes out. */
    private Point nextHaunt(LocalPlayer p) {
        Pos best = null;
        for (var e : haunts.entrySet())
            if (best == null || e.getValue() < haunts.get(best)) best = e.getKey();
        if (best == null) return entrance();
        haunts.put(best, Time.millis());
        return new Point((best.x() << 3) + 4, (best.y() << 3) + 4, (best.z() << 3) + 4);
    }

    private Steering.Status move(Minecraft mc, LocalPlayer p, WorldView.Grid g, List<Point> others, boolean cameraFree, double limit, long now) {
        Steering.Status s = walk.tick(mc, p, g, others, cameraFree, limit, now);
        boolean trying = limit > 0 && cameraFree && s != Steering.Status.ARRIVED && s != Steering.Status.IDLE;
        if (!trying || anchor == null || p.position().distanceTo(anchor) > 1.2) {
            anchor = p.position();
            anchorAt = now;
        } else if (Config.stuckOn && now - anchorAt > Config.stuckSeconds * 1000L) {
            anchor = null;
            Chat.log("stuck at " + p.blockPosition().toShortString() + " (" + status + "), " + walk.stats());
            if (++stuckInARow >= 3) {
                stuckInARow = 0;
                leave("stuck three times", false);
            } else {
                Chat.msg("Stuck for " + Config.stuckSeconds + " s, /warp spider.");
                send(mc, "warp spider", now);
                walk.reset();
                minesSince = 0;
                placeSince = now;
                startTrip();
            }
        }
        return s;
    }

    // ---- leaving ----------------------------------------------------------------------------------------------------

    /** Leaves when the cooldown allows it. */
    private boolean tryLeave(LobbyRules.Leave why, long now) {
        long wait = lastSwap + Config.swapCooldown * 1000L - now;
        if (lastSwap != 0 && wait > 0) return false;
        leave(why.text(), false);
        return true;
    }

    private void leave(String why, boolean noLimit) {
        Minecraft mc = Minecraft.getInstance();
        long now = Time.millis();
        if (!noLimit && Config.swapLimitOn && ++swapsInARow > Config.swapLimit) {
            stop(Config.swapLimit + " lobbies in a row were no good, the last one because " + why);
            return;
        }
        swaps++;
        left.add(why);
        if (left.size() > 12) left.remove(0);
        Chat.msg("Leaving: " + why + ".");
        idle(mc);
        leaving = true;
        lastSwap = now;
        tries = 0;
        status = "Changing lobby";
        send(mc, "is", now);
    }

    // ---- numbers ----------------------------------------------------------------------------------------------------

    private void watchRespawns(WorldView.Grid g, long now) {
        mined.entrySet().removeIf(e -> {
            Pos b = e.getKey();
            long ago = now - e.getValue();
            if (ago < 2000 || !g.gravel(b.x(), b.y(), b.z())) return ago > 600_000;
            respawn = "a block came back after " + ago / 1000 + " s";
            return true;
        });
    }

    private static double flintPerBlock(LocalPlayer p) {
        return Items.hasFlintShovel(p) ? 1 : 0.1;
    }

    /** Flint this lobby still holds as far as it is loaded, or -1 before it was counted. */
    int flintLeft(LocalPlayer p) {
        return gravel < 0 ? -1 : (int) Math.round(gravel * flintPerBlock(p));
    }

    /** Turns the blocks that went since the last call into flint. */
    private void countFlint(LocalPlayer p) {
        flint += (miner.blocks - blocksCounted) * flintPerBlock(p) * (1 + Math.max(0, Config.fortune) / 100);
        blocksCounted = miner.blocks;
    }

    int flintMined() {
        return (int) flint;
    }

    long ranMs() {
        return ranMs + (running ? Time.millis() - startedAt : 0);
    }

    public String status() {
        return status;
    }

    Place place() {
        return place;
    }

    int gravel() {
        return gravel;
    }

    String respawn() {
        return respawn;
    }

    List<String> reasonsLeft() {
        return left;
    }

    int cooldownLeft() {
        return lastSwap == 0 ? 0 : (int) Math.max(0, (lastSwap + Config.swapCooldown * 1000L - Time.millis()) / 1000);
    }
}
