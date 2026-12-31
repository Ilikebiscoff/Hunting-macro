package com.nablzz.addons;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.nablzz.addons.fusion.FusionMachine;
import com.nablzz.addons.minerzombie.MinerZombieHunting;
import com.nablzz.addons.movement.Movement;
import com.nablzz.addons.mushroom.GlowingMushroomMod;
import com.nablzz.addons.safety.Safety;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;

/**
 * Nablzz Addons: all macros and tools in one mod, with one screen (Right Shift or /nablzz), one safety section and
 * one updater. Only one macro runs at a time.
 */
public class NablzzAddons implements ClientModInitializer {
    /** Id of the General module (not a feature) for {@link #openGui}. */
    public static final String GENERAL = "general";
    /** Id of the start page for {@link #openGui}. */
    public static final String HOME = "home";

    private static KeyMapping openKey;
    private static volatile String pendingGui;

    /** Opens the settings screen on the module with this id as soon as it is possible (a tick later, after chat closes). */
    public static void openGui(String moduleId) {
        pendingGui = moduleId;
    }

    @Override
    public void onInitializeClient() {
        Prefs.init();
        Report.init();
        Updater.cleanOld();
        Safety.init();
        Movement.init();
        // Add new features here: they get their own module in the settings screen automatically.
        Features.register(new MinerZombieHunting());
        Features.register(new GlowingMushroomMod());
        Features.register(new com.nablzz.addons.flint.FlintFeature());
        Features.register(new com.nablzz.addons.mudworm.MudwormMacro());
        Features.register(new FusionMachine());
        Features.register(new com.nablzz.addons.book.BookFeature());
        Features.register(new com.nablzz.addons.hollows.HollowsFeature());
        Features.register(new com.nablzz.addons.planner.ProfitPlanner());
        Features.register(new com.nablzz.addons.flipper.FlipperModule());
        Features.register(new com.nablzz.addons.stats.StatsModule());
        Features.register(new AvoidModule());
        Features.register(new com.nablzz.addons.safety.SafetyModule());
        com.nablzz.addons.stats.SessionLog.init();
        com.nablzz.addons.arcade.Arcade.init();

        openKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.nablzzaddons.open_gui",
                InputConstants.Type.KEYBOARD, InputConstants.KEY_RSHIFT, KeyMapping.Category.MISC));
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> Updater.onJoin());

        ClientTickEvents.START_CLIENT_TICK.register(mc -> {
            while (openKey.consumeClick()) {
                if (pendingGui == null) pendingGui = HOME;
            }
            if (pendingGui != null) {
                if (mc.gui.screen() == null && mc.player != null) {
                    String m = pendingGui;
                    pendingGui = null;
                    mc.gui.setScreen(new NablzzScreen(m));
                } else if (mc.gui.screen() != null && !(mc.gui.screen() instanceof ChatScreen)) {
                    pendingGui = null; // some other screen is open: ignore
                }
            }
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            var root = LiteralArgumentBuilder.<FabricClientCommandSource>literal("nablzz");
            root.executes(c -> {
                openGui(HOME);
                return 1;
            });
            root.then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("stop").executes(c -> {
                Minecraft mc = Minecraft.getInstance();
                Features.stopAll(mc);
                Notify.msg("Everything stopped.");
                return 1;
            }));
            root.then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("report").executes(c -> {
                Report.run(Minecraft.getInstance());
                return 1;
            }));
            root.then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("version").executes(c -> {
                Notify.msg(Updater.versionInfo());
                return 1;
            }));
            root.then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("update")
                    .executes(c -> {
                        Updater.run(false, true);
                        return 1;
                    })
                    .then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("check").executes(c -> {
                        Updater.run(false, false);
                        return 1;
                    })));
            root.then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("panic").executes(c -> {
                Safety.panic();
                return 1;
            }));
            root.then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("help").executes(c -> {
                help();
                return 1;
            }));
            for (Feature f : Features.all()) root.then(featureCommand(f));
            dispatcher.register(root);
        });
    }

    /** /nablzz &lt;id&gt; opens the settings of a feature; the ones with a Start button also get start and stop. */
    private static LiteralArgumentBuilder<FabricClientCommandSource> featureCommand(Feature f) {
        var cmd = LiteralArgumentBuilder.<FabricClientCommandSource>literal(f.id()).executes(c -> {
            openGui(f.id());
            return 1;
        });
        if (!f.hasRunButton()) return cmd;
        cmd.then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("start").executes(c -> {
            if (f.isRunning()) Notify.msg(f.name() + " is already running.");
            else f.start(Minecraft.getInstance());
            return 1;
        }));
        cmd.then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("stop").executes(c -> {
            if (f.isRunning()) f.stop(Minecraft.getInstance());
            else Notify.msg(f.name() + " is not running.");
            return 1;
        }));
        return cmd;
    }

    private static void help() {
        Notify.msg("/nablzz - the start page (also Right Shift)");
        for (Feature f : Features.all()) {
            Notify.msg("/nablzz " + f.id() + (f.hasRunButton() ? " [start | stop]" : "") + " - " + f.name());
        }
        Notify.msg("/nablzz stop - stop every macro");
        Notify.msg("/nablzz panic - stop every macro and let go of all keys");
        Notify.msg("/nablzz report | version | update [check]");
    }
}
