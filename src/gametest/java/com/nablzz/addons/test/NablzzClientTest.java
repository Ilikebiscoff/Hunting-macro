package com.nablzz.addons.test;

import com.mojang.blaze3d.platform.InputConstants;
import com.nablzz.addons.Feature;
import com.nablzz.addons.Features;
import com.nablzz.addons.NablzzScreen;
import com.nablzz.addons.Report;
import com.nablzz.addons.book.Bazaar;
import com.nablzz.addons.safety.Safety;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Smoke test in a real client and a throwaway world: every page of the menu opens, stopping works, and the shared
 * safety section stops a macro after a teleport it did not expect. The screenshots end up next to the release.
 */
public final class NablzzClientTest implements FabricClientGameTest {
    private static final List<String> PHOTOS = List.of("flint", "book", "hollows", "safety", "minerzombie", "mushroom");
    private static final List<String> problems = new ArrayList<>();

    @Override
    public void runTest(ClientGameTestContext context) {
        Bazaar.online = false; // no calls to other servers from the pages that are opened here
        context.getInput().resizeWindow(1280, 800);
        context.runOnClient(mc -> {
            mc.options.guiScale().set(2);
            mc.resizeGui();
        });
        try (var world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            world.getServer().runCommand("gamemode creative @a");
            world.getServer().runCommand("gamerule spawn_mobs false");
            world.getServer().runCommand("time set noon");
            context.waitTicks(20);
            pages(context);
            stopping(context);
            teleport(context, world);
        }
        if (!problems.isEmpty()) throw new AssertionError(problems.size() + " problems:\n" + String.join("\n", problems));
    }

    // ---- parts ------------------------------------------------------------------------------------------------

    private static void pages(ClientGameTestContext c) {
        open(c, "home");
        c.takeScreenshot("home");
        List<String> ids = c.computeOnClient(mc -> Features.all().stream().map(Feature::id).toList());
        for (String id : PHOTOS) check(ids.contains(id), "feature " + id + " is registered");
        check(ids.stream().distinct().count() == ids.size(), "every feature has its own id: " + ids);
        for (String id : ids) {
            open(c, id);
            check(id.equals(shown(c)), "the page of " + id + " opens");
            if (PHOTOS.contains(id)) c.takeScreenshot(id);
            check(!c.computeOnClient(Report::build).contains("[Nablzz] settings of"), "the settings of " + id + " could be built");
        }
        open(c, "mushroom");
        c.runOnClient(mc -> ((NablzzScreen) mc.gui.screen()).switchTab("Movement"));
        c.waitTicks(10);
        c.takeScreenshot("movement");
        // a page that cannot be built or a macro that cannot stop only leaves a line in the report
        check(!c.computeOnClient(Report::build).contains("[Nablzz] settings of"), "every page could be built");
        c.setScreen(() -> null);
        c.waitTicks(5);

        command(c, "/book catalogue");
        c.waitTicks(10);
        check("book".equals(shown(c)), "/book catalogue opens the Book Combiner");
        c.takeScreenshot("book-catalogue");
        c.runOnClient(mc -> mc.gui.screen().onClose());
        c.waitTicks(2);
        check(c.computeOnClient(mc -> mc.gui.screen() == null), "the menu closes");
    }

    private static void stopping(ClientGameTestContext c) {
        c.runOnClient(mc -> {
            Features.byId("book").start(mc);
            check(!Features.byId("book").isRunning(), "the Book Combiner does not start without a book and chests");
            Features.stopAll(mc);
            Safety.panic();
        });
        check(!c.computeOnClient(Report::build).contains("failed to stop"), "every macro could be stopped");
        c.waitTicks(5);
        check(c.computeOnClient(mc -> Features.all().stream().noneMatch(f -> f.category().equals("Macros") && f.isRunning())), "no macro is running");
    }

    private static void teleport(ClientGameTestContext c, TestSingleplayerContext w) {
        Fake fake = new Fake();
        c.runOnClient(mc -> {
            Features.register(fake);
            fake.start(mc);
        });
        pause(c, 4000);
        check(fake.running, "a macro is left alone when nothing happens");
        move(w);
        check(until(c, 10, () -> !fake.running), "an unexpected teleport stops the macro");
        c.takeScreenshot("safety-stop");

        pause(c, 2000);
        c.setScreen(() -> null);
        c.runOnClient(fake::start);
        pause(c, 4000);
        c.runOnClient(mc -> Safety.expectTeleport(60_000));
        move(w);
        pause(c, 3000);
        check(fake.running, "an expected teleport does not stop it");

        c.runOnClient(mc -> Safety.panic());
        check(until(c, 5, () -> !fake.running), "panic stops it");
    }

    // ---- helpers ----------------------------------------------------------------------------------------------

    private static void check(boolean ok, String what) {
        System.out.println("[NABLZZ] " + (ok ? "ok    " : "WRONG ") + what);
        if (!ok) problems.add(what);
    }

    private static void open(ClientGameTestContext c, String id) {
        c.setScreen(() -> new NablzzScreen(id));
        c.waitTicks(10);
    }

    /** Id of the page that is open, or "none". */
    private static String shown(ClientGameTestContext c) {
        return c.computeOnClient(mc -> mc.gui.screen() instanceof NablzzScreen s ? s.currentModule() : "none");
    }

    private static void command(ClientGameTestContext c, String text) {
        c.runOnClient(mc -> mc.gui.setScreen(new ChatScreen("", false)));
        c.waitTicks(2);
        c.getInput().typeChars(text);
        c.waitTicks(2);
        c.getInput().pressKey(InputConstants.KEY_RETURN);
        c.waitTicks(3);
    }

    /** The server puts the player 60 blocks further. */
    private static void move(TestSingleplayerContext w) {
        w.getServer().runOnServer(s -> {
            var p = s.getPlayerList().getPlayers().get(0);
            p.teleportTo(p.getX() + 60, p.getY(), p.getZ());
        });
    }

    /** Real time, because the safety section uses the clock and ticks can be faster or slower here. */
    private static void pause(ClientGameTestContext c, long ms) {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) c.waitTicks(2);
    }

    private static boolean until(ClientGameTestContext c, int seconds, BooleanSupplier ok) {
        long end = System.currentTimeMillis() + seconds * 1000L;
        while (System.currentTimeMillis() < end) {
            if (ok.getAsBoolean()) return true;
            c.waitTicks(2);
        }
        return ok.getAsBoolean();
    }

    /** A macro that only says that it is running. */
    private static final class Fake implements Feature {
        volatile boolean running;

        @Override
        public String id() {
            return "test";
        }

        @Override
        public String name() {
            return "Test macro";
        }

        @Override
        public boolean moves() {
            return true;
        }

        @Override
        public void init() {
        }

        @Override
        public boolean isRunning() {
            return running;
        }

        @Override
        public String status() {
            return running ? "Running" : "Stopped";
        }

        @Override
        public void start(Minecraft mc) {
            Features.starting(id(), mc);
            running = true;
        }

        @Override
        public void stop(Minecraft mc) {
            running = false;
        }

        @Override
        public void buildScreen(NablzzScreen.Builder ui) {
            ui.tab("Test", "T");
            ui.section("Test");
            ui.note("Only used by the test.");
        }

        @Override
        public void saveSettings() {
        }
    }
}
