package com.nablzz.addons;

import com.nablzz.addons.mudworm.Macro;
import com.nablzz.addons.mushroom.AvoidList;
import com.nablzz.addons.safety.Safety;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

/**
 * The avoid list for every macro: names of players you don't want to share a lobby with (friends, other macroers).
 * Glowing Mushrooms and Flint check it themselves; this class adds the same check for the other lobby-bound macros
 * while they run: Galatea Mudworm swaps lobby, the others are stopped by the safety section.
 */
public final class AvoidPlayers {
    private AvoidPlayers() {}

    /** Set in the Avoid list module / by /nablzz avoid. */
    public static volatile boolean enabled = true;

    public static final AvoidList LIST = load();
    /** Macros that change lobby by themselves when a listed player is around. */
    private static final Set<String> SWAPS_ITSELF = Set.of("mushroom", "mudworm", "flint");
    private static int ticks;

    private static AvoidList load() {
        Path dir = FabricLoader.getInstance().getConfigDir();
        Path now = dir.resolve("nablz_avoid.json"), old = dir.resolve("glowingmushroom_avoid.json");
        boolean migrate = !Files.exists(now) && Files.exists(old); // the list used to belong to Glowing Mushrooms only
        AvoidList l = new AvoidList(now);
        if (migrate) for (String n : new AvoidList(old).list()) l.add(n);
        return l;
    }

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(AvoidPlayers::tick);
    }

    private static void tick(Minecraft mc) {
        if (++ticks < 20) return; // once a second is plenty
        ticks = 0;
        if (!enabled || mc.player == null || LIST.isEmpty()) return;
        String who = LIST.scan(mc);
        Macro m = Macro.INSTANCE;
        if (who == null) {
            m.avoidClear();
            return;
        }
        for (Feature f : Features.all()) {
            if (f.moves() && f.isRunning() && !SWAPS_ITSELF.contains(f.id())) {
                Safety.trigger(Safety.Event.AVOIDED_PLAYER, who + " is in this lobby. Change lobby, then start again");
                break;
            }
        }
        if (m.running()) m.avoidSwap(mc, who);
    }
}
