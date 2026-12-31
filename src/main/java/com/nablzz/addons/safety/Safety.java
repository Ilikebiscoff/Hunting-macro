package com.nablzz.addons.safety;

import com.mojang.blaze3d.platform.InputConstants;
import com.nablzz.addons.Feature;
import com.nablzz.addons.Features;
import com.nablzz.addons.NablzzScreen;
import com.nablzz.addons.Notify;
import com.nablzz.addons.Ui;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * The one safety section for every macro: something unexpected happens, all macros stop and the player is alerted.
 * It only stops and tells; it never acts for the player.
 */
public final class Safety {
    private Safety() {}

    public enum Event {
        TELEPORT("Teleported", "The server moves you while no warp or teleport of the macro is going on.", true),
        ROTATION("Camera turned", "The server turns your camera.", true),
        SLOT_CHANGE("Hotbar slot changed", "The server switches the item you hold.", true),
        CONTAINER("Menu opened", "A chest or menu opens that the macro did not ask for.", true),
        WORLD_CHANGE("World changed", "You end up in another lobby or island. Off by default: the macros find their way back themselves.", false),
        LOW_HEALTH("Low health", "Your health drops below the limit under Sensitivity.", true),
        DEATH("Died", "You die. Off by default: the macros find their way back themselves.", false),
        INVENTORY_FULL("Inventory full", "No free slot is left. Only for macros that collect items.", true),
        DISCONNECT("Disconnected", "The connection is lost or you are kicked. See the Reconnect tab for coming back.", true),
        NAME_IN_CHAT("Name in chat", "Another player says your name in chat.", true),
        AVOIDED_PLAYER("Avoided player", "Somebody from your avoid list is in the lobby and the macro cannot change lobby itself.", true),
        MACRO_PROBLEM("Macro problem", "A macro gives up because it is stuck or misses something.", true);

        public final String label, hint;
        final boolean byDefault;

        Event(String label, String hint, boolean byDefault) {
            this.label = label;
            this.hint = hint;
            this.byDefault = byDefault;
        }
    }

    private static final long BANNER_MS = 10_000, KEY_GRACE_MS = 1000, SOUND_GAP_MS = 1000, DEBOUNCE_MS = 3000;
    private static final int FULL_TICKS = 60, LOW_TICKS = 3;

    static final EventLog LOG = new EventLog();
    static final Reconnect RECONNECT = new Reconnect();
    private static final Map<String, BooleanSupplier> COLLECTORS = new HashMap<>();

    private static KeyMapping panicKey;
    private static boolean panicPressed, stopping, dead;
    private static int releaseTicks, lowTicks, fullTicks, soundsLeft;
    private static long lastAlert, lastPanic, nextSound, bannerAt, bannerUntil;
    private static String bannerTitle = "", bannerText = "";

    /** Registers events and the panic key. Called once from NablzzAddons before the features. */
    public static void init() {
        SafetySettings.load();
        panicKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.nablzzaddons.panic",
                InputConstants.Type.KEYBOARD, InputConstants.KEY_P, KeyMapping.Category.MISC));
        ClientTickEvents.START_CLIENT_TICK.register(Safety::tick);
        ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> RECONNECT.onJoin(mc));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> RECONNECT.onDisconnect());
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay) onChat(message.getString());
        });
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("nablzzaddons", "safety"), (g, delta) -> drawBanner(g));
    }

    /** A macro is about to be moved on purpose (warp command, etherwarp, lobby swap): no TELEPORT/ROTATION/WORLD_CHANGE for this long. */
    public static void expectTeleport(long ms) {
        PacketWatch.MOVES.ignoreUntil(System.currentTimeMillis() + ms);
    }

    /** A macro is about to open a menu on purpose: no CONTAINER for this long. */
    public static void expectScreen(long ms) {
        PacketWatch.screenUntil = Math.max(PacketWatch.screenUntil, System.currentTimeMillis() + ms);
    }

    /** INVENTORY_FULL applies to this macro while {@code collecting} says so (it is at its spot and picks things up). */
    public static void watchInventory(String featureId, BooleanSupplier collecting) {
        COLLECTORS.put(featureId, collecting);
    }

    /**
     * Something happened: if this event is switched on, stop every macro and alert the player. Returns true if it
     * stopped them; false = nothing was done, so a macro that gives up still has to stop itself.
     */
    public static boolean trigger(Event event, String detail) {
        if (stopping || !SafetySettings.enabled || !SafetySettings.on(event)) return false;
        List<Feature> running = running();
        // a macro may report its problem just after it stopped itself
        if (running.isEmpty() && (event != Event.MACRO_PROBLEM || System.currentTimeMillis() - lastAlert < DEBOUNCE_MS)) return false;
        stopAll();
        alert(event.label, detail, names(running));
        return true;
    }

    /** Panic key / button: stop everything now, release all keys. */
    public static void panic() {
        long now = System.currentTimeMillis();
        String macros = names(running());
        stopAll();
        soundsLeft = 0;
        bannerUntil = 0;
        if (now - lastPanic < 500) return;
        lastPanic = now;
        LOG.add(now, "Panic key", macros, "you stopped everything");
        Notify.msg("Panic: everything stopped" + (macros.isEmpty() ? "." : " (" + macros + ")."));
    }

    /** Whether the shared reconnect may bring a macro back after a lost connection (never after a kick or ban). */
    public static boolean reconnectEnabled() {
        return SafetySettings.reconnect;
    }

    // ---- stopping and telling ------------------------------------------------------------------

    /** The macros that run now. Visuals such as waypoints are not macros. */
    private static List<Feature> running() {
        List<Feature> out = new ArrayList<>();
        for (Feature f : Features.all()) if (f.isRunning() && !f.category().equals("Visuals")) out.add(f);
        return out;
    }

    private static String names(List<Feature> list) {
        StringBuilder b = new StringBuilder();
        for (Feature f : list) b.append(b.isEmpty() ? "" : ", ").append(f.name());
        return b.toString();
    }

    private static void stopAll() {
        Minecraft mc = Minecraft.getInstance();
        stopping = true;
        try {
            Features.stopAll(mc);
        } finally {
            stopping = false;
            RECONNECT.cancel();
            PacketWatch.clear();
            releaseKeys(mc);
            releaseTicks = 2; // a macro that reported this in the middle of its own tick may still press something
        }
    }

    private static void releaseKeys(Minecraft mc) {
        Options o = mc.options;
        for (KeyMapping k : new KeyMapping[]{o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keySprint, o.keyShift, o.keyAttack, o.keyUse}) {
            if (!k.isDown()) continue;
            k.setDown(false);
            if (k.isDown()) k.setDown(true); // keys set to "toggle": a second press releases
        }
    }

    /** The connection was lost while this macro was running. */
    static void disconnected(String featureId, String why) {
        stopAll();
        Feature f = Features.byId(featureId);
        if (SafetySettings.enabled && SafetySettings.on(Event.DISCONNECT)) alert(Event.DISCONNECT.label, why, f == null ? featureId : f.name());
    }

    static void testAlert() {
        alert("Test", "this is what an alert looks like", "");
    }

    private static void alert(String what, String detail, String macros) {
        long now = System.currentTimeMillis();
        lastAlert = now;
        String text = detail == null || detail.isBlank() ? "" : detail.strip();
        if (!macros.isEmpty() && text.startsWith(macros + ": ")) text = text.substring(macros.length() + 2); // said once is enough
        LOG.add(now, what, macros, text);
        String line = what + (text.isEmpty() ? "" : ": " + text);
        Notify.msg("§c" + (macros.isEmpty() ? line : macros + " stopped. " + line));
        if (SafetySettings.sound) {
            soundsLeft = SafetySettings.soundRepeats;
            nextSound = now;
        }
        bannerTitle = macros.isEmpty() ? what : macros + " stopped";
        bannerText = line;
        bannerAt = now;
        bannerUntil = SafetySettings.banner ? now + BANNER_MS : 0;
    }

    private static void drawBanner(GuiGraphicsExtractor g) {
        if (System.currentTimeMillis() >= bannerUntil) return;
        int maxW = Math.max(120, Math.min(360, g.guiWidth() - 20));
        List<String> lines = Ui.wrap(bannerText, maxW - 20);
        int w = Ui.tw(bannerTitle) + 24;
        for (String l : lines) w = Math.max(w, Ui.tw(l) + 20);
        w = Math.min(maxW, w);
        int h = 34 + lines.size() * 11;
        int x = (g.guiWidth() - w) / 2, y = g.guiHeight() / 5, cx = x + w / 2;
        Ui.shadow(g, x, y, w, h, 5);
        Ui.rrb(g, x, y, w, h, 5, 0xF02A1216, Ui.BAD);
        Ui.textC(g, Ui.fit(bannerTitle, w - 16), cx, y + 7, Ui.BAD);
        for (int i = 0; i < lines.size(); i++) Ui.textC(g, lines.get(i), cx, y + 20 + i * 11, Ui.TEXT);
        Ui.textC(g, "Press a key to hide this", cx, y + h - 12, Ui.MUTED);
    }

    // ---- keys ----------------------------------------------------------------------------------

    static String panicKeyName() {
        return panicKey == null || panicKey.isUnbound() ? "not set" : panicKey.getTranslatedKeyMessage().getString();
    }

    /** Any key or mouse button pressed in the world (from the mixin). */
    public static void onKey(InputConstants.Key key) {
        if (panicKey == null) return;
        if (!panicKey.isUnbound() && key.equals(KeyMappingHelper.getBoundKeyOf(panicKey))) panicPressed = true;
        if (System.currentTimeMillis() - bannerAt > KEY_GRACE_MS) {
            bannerUntil = 0;
            soundsLeft = 0;
        }
    }

    /** A key pressed in a screen (from the mixin): the panic key also works in menus, but not while typing. */
    public static void onScreenKey(Screen screen, KeyEvent event) {
        if (panicKey == null || !(screen instanceof AbstractContainerScreen<?> || screen instanceof NablzzScreen)) return;
        if (screen.getFocused() instanceof EditBox) return;
        if (panicKey.matches(event)) panicPressed = true;
    }

    // ---- detection -----------------------------------------------------------------------------

    private static void tick(Minecraft mc) {
        PacketWatch.clientThread = Thread.currentThread();
        long now = System.currentTimeMillis();
        while (panicKey.consumeClick()) panicPressed = true;
        if (panicPressed) {
            panicPressed = false;
            panic();
        } else if (releaseTicks > 0) {
            releaseTicks--;
            releaseKeys(mc);
        }
        if (soundsLeft > 0 && now >= nextSound) {
            soundsLeft--;
            nextSound = now + SOUND_GAP_MS;
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 0.6F, SafetySettings.soundVolume / 100F));
        }
        if (mc.level == null || mc.player == null) {
            RECONNECT.offline(mc, now);
            return;
        }
        PacketWatch.checkWorld(mc, now);
        List<Feature> running = running();
        RECONNECT.connected(mc, now, running);
        if (running.isEmpty()) {
            PacketWatch.clear();
            lowTicks = fullTicks = 0;
            dead = false;
            return;
        }
        watch(mc.player, now, running);
    }

    /** Looks at what happened since the last tick. Stops at the first event that stopped the macros. */
    private static void watch(LocalPlayer p, long now, List<Feature> running) {
        boolean settled = now - PacketWatch.arrivedAt > 2000; // health comes a moment after the world
        if (!p.isDeadOrDying()) dead = false;
        else if (!dead && settled) {
            dead = true;
            if (died(now)) return;
        }
        if (PacketWatch.worldChanged) {
            PacketWatch.worldChanged = false;
            if (trigger(Event.WORLD_CHANGE, "you are in another world or lobby")) return;
        }
        if (PacketWatch.containerOpened) {
            PacketWatch.containerOpened = false;
            if (trigger(Event.CONTAINER, "a menu opened that the macro did not ask for")) return;
        }
        String s = PacketWatch.slotChange;
        PacketWatch.slotChange = null;
        if (s != null && trigger(Event.SLOT_CHANGE, s)) return;
        s = PacketWatch.MOVES.takeMove(now);
        if (s != null && trigger(Event.TELEPORT, s)) return;
        s = PacketWatch.MOVES.takeTurn(now);
        if (s != null && trigger(Event.ROTATION, s)) return;

        boolean low = settled && !p.isDeadOrDying() && p.getHealth() < p.getMaxHealth() * SafetySettings.lowHealth / 100f;
        lowTicks = low ? lowTicks + 1 : 0;
        if (lowTicks >= LOW_TICKS && trigger(Event.LOW_HEALTH, "below " + SafetySettings.lowHealth + "%")) return;

        fullTicks = collecting(running) && p.getInventory().getFreeSlot() < 0 ? fullTicks + 1 : 0;
        if (fullTicks >= FULL_TICKS) trigger(Event.INVENTORY_FULL, "no free slot left");
    }

    private static boolean collecting(List<Feature> running) {
        for (Feature f : running) {
            BooleanSupplier b = COLLECTORS.get(f.id());
            if (b != null && b.getAsBoolean()) return true;
        }
        return false;
    }

    private static boolean died(long now) {
        PacketWatch.MOVES.died(now);
        return trigger(Event.DEATH, "you died");
    }

    private static void onChat(String raw) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || running().isEmpty()) return;
        String text = raw.replaceAll("§.", "").strip();
        if (text.startsWith("☠ You ") || text.startsWith("You died")) {
            died(System.currentTimeMillis());
            return;
        }
        String who = NameMention.by(text, mc.player.getName().getString());
        if (who != null) trigger(Event.NAME_IN_CHAT, who + " said your name");
    }

    static void report(java.util.function.Consumer<String> out) {
        out.accept("on=" + SafetySettings.enabled + " reconnect=" + SafetySettings.reconnect + " (" + RECONNECT.status() + ")");
        for (EventLog.Entry e : LOG.list()) out.accept(SafetyModule.time(e.time()) + "  " + e.what() + " [" + e.macro() + "] " + e.detail());
    }
}
