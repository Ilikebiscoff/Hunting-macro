package com.nablzz.addons.flint;

import com.mojang.blaze3d.platform.InputConstants;
import com.nablzz.addons.Feature;
import com.nablzz.addons.NablzzAddons;
import com.nablzz.addons.NablzzScreen;
import com.nablzz.addons.Ui;
import com.nablzz.addons.flint.logic.Place;
import com.nablzz.addons.flint.path.NavPath;
import com.nablzz.addons.flint.path.Point;
import com.nablzz.addons.flint.path.Pos;
import com.nablzz.addons.movement.MoveMode;
import com.nablzz.addons.movement.Movement;
import com.nablzz.addons.safety.Safety;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/** The flint macro as a feature of Nablzz Addons: events, the toggle key, /flint, boxes and settings. */
public final class FlintFeature implements Feature {
    static final String ID = "flint";
    private static final Macro M = Macro.INSTANCE;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String name() {
        return "Flint";
    }

    @Override
    public String description() {
        return "Goes to the Gravel Mines and mines flint";
    }

    @Override
    public String island() {
        return "Spider's Den";
    }

    @Override
    public boolean moves() {
        return true;
    }

    @Override
    public void init() {
        Config.load();
        M.route.load();
        Movement.defaultMode(ID, MoveMode.WALK);
        Safety.watchInventory(ID, () -> M.running() && M.place() == Place.MINES);

        // the name it had in the old mod, so a key that was set stays set
        KeyMapping toggle = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.flint-macro.toggle",
                InputConstants.UNKNOWN.getValue(), KeyMapping.Category.MISC));
        ClientTickEvents.START_CLIENT_TICK.register(mc -> {
            while (toggle.consumeClick()) M.toggle();
            M.tick(mc);
        });
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (overlay) M.boost.onActionBar(message.getString());
            else M.onChat(message.getString());
        });
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("flint-macro", "status"), (g, delta) -> Hud.render(g));
        LevelExtractionEvents.END_EXTRACTION.register(context -> {
            M.frame(Minecraft.getInstance());
            if (M.running()) draw();
        });
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registry) -> dispatcher.register(ClientCommands.literal("flint")
                .executes(c -> {
                    NablzzAddons.openGui(ID);
                    return 1;
                })
                .then(ClientCommands.literal("start").executes(c -> run(this::start)))
                .then(ClientCommands.literal("stop").executes(c -> run(this::stop)))
                .then(ClientCommands.literal("dev").executes(c -> run(Dev::copy)))));
    }

    /** After the chat screen has closed. */
    private static int run(Consumer<Minecraft> action) {
        Minecraft mc = Minecraft.getInstance();
        mc.schedule(() -> action.accept(mc));
        return 1;
    }

    @Override
    public boolean isRunning() {
        return M.running();
    }

    @Override
    public String status() {
        return M.status();
    }

    @Override
    public void start(Minecraft mc) {
        M.start();
    }

    @Override
    public void stop(Minecraft mc) {
        M.stop(null);
    }

    @Override
    public void saveSettings() {
        Config.save();
    }

    @Override
    public Map<String, Double> sessionCounters() {
        Map<String, Double> m = new LinkedHashMap<>();
        m.put("Flint", (double) M.flintMined());
        m.put("Gravel", (double) M.miner.blocks);
        m.put("Lobby changes", (double) M.swaps);
        m.put("Teleports", (double) M.hops);
        return m;
    }

    @Override
    public String sessionMain() {
        return "Flint";
    }

    @Override
    public void report(Consumer<String> out) {
        for (String line : Dev.report(Minecraft.getInstance()).split("\n")) out.accept(line);
    }

    // ---- boxes and path line ----------------------------------------------------------------------------------

    private static void draw() {
        int c = Ui.accent;
        if (Config.boxes) {
            Pos now = M.miner.target();
            if (M.walk.stand() != null) for (Pos t : M.walk.stand().targets()) if (!t.equals(now)) box(t, c, 1.5f, 0x20);
            if (now != null) box(now, 0xFFFFFFFF, 2.5f, 0x40);
        }
        NavPath p = M.walk.path();
        if (!Config.pathLine || p == null) return;
        for (int i = 1; i < p.points().size(); i++) Gizmos.line(vec(p.points().get(i - 1)), vec(p.points().get(i)), c, 3f).setAlwaysOnTop();
    }

    private static Vec3 vec(Point p) {
        return new Vec3(p.x(), p.y() + 0.1, p.z());
    }

    private static void box(Pos b, int color, float width, int alpha) {
        Gizmos.cuboid(new BlockPos(b.x(), b.y(), b.z()), GizmoStyle.strokeAndFill(color, width, Ui.withAlpha(color, alpha))).setAlwaysOnTop();
    }

    // ---- settings ---------------------------------------------------------------------------------------------

    @Override
    public void buildScreen(NablzzScreen.Builder ui) {
        Minecraft mc = Minecraft.getInstance();

        ui.tab("Dashboard", "D");
        ui.section("Overview");
        ui.hero(() -> M.running() ? M.status() : "Needs a Flint Shovel in the hotbar and the scroll for /warp spider.", "Flint in the Gravel Mines");
        ui.tiles(() -> new String[][]{
                {String.format("%,d", M.flintMined()), "Flint (estimate)"},
                {Hud.clock(M.ranMs()), "Run time"},
                {mc.player == null || M.gravel() < 0 ? "-" : String.format("%,d", M.flintLeft(mc.player)), "Left in lobby"},
                {"" + M.players.inMines(), "Players in mines"},
                {"" + M.swaps, "Lobby changes"},
                {"" + M.hops, "Teleports"},
        });
        ui.note("Hypixel does not allow macros: using this can get your account banned.");
        ui.button("Copy report", "Everything needed to find a problem, copied to your clipboard. Same as /flint dev.", "Copy", false, () -> Dev.copy(mc));

        ui.tab("Mining", "M");
        ui.section("Mining");
        ui.toggle("Quick mining", "Turns to the next block while the game pauses after the last one, with the button held.", () -> Config.quickMining, v -> Config.quickMining = v);
        ui.toggle("Mine while walking", "Off: only mines when it has reached a spot.", () -> Config.mineWhileWalking, v -> Config.mineWhileWalking = v);
        ui.toggle("Allow other shovels", "Without a Flint Shovel gravel gives flint only 10% of the time.", () -> Config.anyTool, v -> Config.anyTool = v);
        ui.dslider("Turning speed", "How fast the camera may turn.", 90, 500, 10, () -> Config.turnSpeed, v -> Config.turnSpeed = v, "%.0f°/s");
        ui.dslider("Reach", "How far it mines.", 3, 4.5, 0.1, () -> Config.reach, v -> Config.reach = v, "%.1f blocks");

        ui.tab("Stats", "S");
        ui.section("Read from the game");
        ui.toggle("Read stats on start", "Runs /stats with the shovel in hand and closes it again.", () -> Config.readStats, v -> Config.readStats = v);
        ui.button("Read stats now", "Closes this screen and runs /stats once.", "Read", false, () -> {
            ui.closeScreen();
            M.readStats();
        });
        ui.info("Last", "What it read last.", () -> M.stats.result);
        ui.section("Mining Spread");
        ui.toggle("From your stats", "Off: the number below.", () -> Config.spreadAuto, v -> Config.spreadAuto = v);
        ui.dslider("Value", "Moving this turns reading it from your stats off.", 0, 2000, 5, () -> Config.spread, v -> {
            Config.spread = v;
            Config.spreadAuto = false;
        }, "%.0f");
        ui.section("Mining Fortune");
        ui.toggle("From your stats", "Only used to estimate the flint you got. Off: the number below.", () -> Config.fortuneAuto, v -> Config.fortuneAuto = v);
        ui.dslider("Value", "Moving this turns reading it from your stats off.", 0, 3000, 10, () -> Config.fortune, v -> {
            Config.fortune = v;
            Config.fortuneAuto = false;
        }, "%.0f");
        ui.section("Speed");
        ui.toggle("From your stats", "Only shown for information: walking measures your real speed itself.", () -> Config.speedAuto, v -> Config.speedAuto = v);
        ui.dslider("Value", "Moving this turns reading it from your stats off.", 0, 600, 5, () -> Config.speed, v -> {
            Config.speed = v;
            Config.speedAuto = false;
        }, "%.0f");

        ui.tab("Lobby", "L");
        ui.section("When to leave");
        ui.toggle("Stay in this lobby", "Mines the same lobby forever instead of swapping when it runs low.", () -> Config.stayInLobby, v -> Config.stayInLobby = v);
        ui.toggle("Minimum flint", "Leaves when less flint than this is left in the lobby.", () -> Config.minFlintOn, v -> Config.minFlintOn = v);
        ui.dslider("Least flint", "For the rule above.", 0, 2000, 10, () -> Config.minFlint, v -> Config.minFlint = (int) v, "%.0f");
        ui.toggle("Maximum players", "Leaves when more players than this are in the tunnels for 5 s.", () -> Config.maxPlayersOn, v -> Config.maxPlayersOn = v);
        ui.islider("Most players", "For the rule above.", 0, 20, () -> Config.maxPlayers, v -> Config.maxPlayers = v, "");
        ui.toggle("Check for people first", "Before leaving for that, goes to where they were to see if they are still there.", () -> Config.checkPeople, v -> Config.checkPeople = v);
        ui.islider("Check for at most", "Longest time spent looking.", 5, 60, () -> Config.checkSeconds, v -> Config.checkSeconds = v, " s");
        ui.toggle("Avoid list", "Skips a lobby when somebody from the Avoid list is in it. The names are in the Avoid list module, for all macros.", () -> Config.blacklistOn, v -> Config.blacklistOn = v);
        ui.toggle("Nothing to mine", "New lobby after this long without gravel, stops the third time.", () -> Config.noGravelOn, v -> Config.noGravelOn = v);
        ui.dslider("Without gravel for", "For the rule above.", 15, 300, 5, () -> Config.noGravelSeconds, v -> Config.noGravelSeconds = (int) v, "%.0f s");
        ui.section("Changing lobby");
        ui.dslider("Swap cooldown", "Shortest time between two lobby changes.", 10, 300, 5, () -> Config.swapCooldown, v -> Config.swapCooldown = (int) v, "%.0f s");
        ui.toggle("Swap limit", "Stops after this many bad lobbies in a row.", () -> Config.swapLimitOn, v -> Config.swapLimitOn = v);
        ui.islider("Bad lobbies", "For the limit above.", 2, 30, () -> Config.swapLimit, v -> Config.swapLimit = v, "");

        ui.tab("Movement", "W");
        Movement.addSection(ui, ID);
        ui.section("Way to the mines");
        ui.toggle("Find the way", "Goes from the warp to the mines by itself.", () -> Config.autoTravel, v -> Config.autoTravel = v);
        ui.toggle("Use saved route", "Follows the way that worked before, or one you recorded.", () -> Config.useRoute, v -> Config.useRoute = v);
        ui.info("Route", "The saved way.", () -> M.route.recording() ? "recording" : M.route.size() == 0 ? "none" : M.route.size() + " points");
        ui.button("Record a route", "Press, walk from the warp to the gravel, then press again to save.", "Start / stop", false, M.route::toggleRecording);
        ui.confirmButton("Delete route", "Forgets the saved way.", "Delete", M.route::clear);
        ui.section("Walking");
        ui.toggle("Rogue Sword", "Uses its speed boost whenever it runs out.", () -> Config.sword, v -> Config.sword = v);
        ui.toggle("Look around for gravel", "Goes through the tunnel when there is nothing in reach.", () -> Config.roam, v -> Config.roam = v);
        ui.toggle("Jump over gaps", "Allows jumps across holes. Riskier, usually not needed.", () -> Config.gapJumps, v -> Config.gapJumps = v);
        ui.toggle("Avoid trouble spots", "Remembers for a while where it got stuck.", () -> Config.pathMemory, v -> Config.pathMemory = v);
        ui.toggle("Stuck", "Warps back when it does not move. Third time: new lobby.", () -> Config.stuckOn, v -> Config.stuckOn = v);
        ui.islider("Stuck after", "Seconds without moving.", 2, 15, () -> Config.stuckSeconds, v -> Config.stuckSeconds = v, " s");

        ui.tab("Display", "V");
        ui.section("On the game screen");
        ui.toggle("Status panel", "Status, time and flint.", () -> Config.hud, v -> Config.hud = v);
        ui.islider("Panel left", "Where it is, from the left.", 0, 100, () -> Config.hudX, v -> Config.hudX = v, "%");
        ui.islider("Panel top", "Where it is, from the top.", 0, 100, () -> Config.hudY, v -> Config.hudY = v, "%");
        ui.toggle("Gravel boxes", "Marks the gravel it is mining and going to.", () -> Config.boxes, v -> Config.boxes = v);
        ui.toggle("Path line", "Shows the way it walks.", () -> Config.pathLine, v -> Config.pathLine = v);
    }
}
