package com.nablzz.addons.flint;

import com.nablzz.addons.flint.logic.StatText;
import com.nablzz.addons.safety.Safety;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Opens /stats, reads the numbers from the menu's item texts and closes it. Falls back to the SkyBlock Menu. */
final class StatReader {
    private enum Step { IDLE, STATS, MENU, MENU_PAGE }

    private static final long OPEN_MS = 4000, FILL_MS = 1500;

    private Step step = Step.IDLE;
    private long since, openedAt;
    private Map<StatText.Stat, Double> found = new EnumMap<>(StatText.Stat.class);
    String result = "not read yet";

    boolean running() {
        return step != Step.IDLE;
    }

    void start(Minecraft mc, long now) {
        if (mc.player == null) return;
        found.clear();
        enter(mc, Step.STATS, "stats", now);
    }

    void cancel() {
        step = Step.IDLE;
    }

    private void enter(Minecraft mc, Step s, String command, long now) {
        step = s;
        since = now;
        openedAt = 0;
        Safety.expectScreen(10_000);
        if (command != null) mc.player.connection.sendCommand(command);
    }

    /** One tick; returns true while it is still working. */
    boolean tick(Minecraft mc, long now) {
        if (step == Step.IDLE) return false;
        if (!(mc.gui.screen() instanceof AbstractContainerScreen<?> menu)) {
            if (openedAt != 0) finish(mc); // closed by the player
            else if (now - since > OPEN_MS) next(mc, now);
            return running();
        }
        if (openedAt == 0) openedAt = now;
        int own = menu.getMenu().slots.size() - 36; // the last 36 are the player's inventory
        ItemStack page = null;
        int pageSlot = -1;
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < own; i++) {
            ItemStack st = menu.getMenu().getSlot(i).getItem();
            if (st.isEmpty()) continue;
            String name = Sidebar.plain(st.getHoverName().getString());
            lines.add(name);
            var lore = st.get(DataComponents.LORE);
            if (lore != null) lore.lines().forEach(l -> lines.add(l.getString()));
            if (name.contains("Stats & Equipment") || name.contains("SkyBlock Profile")) {
                page = st;
                pageSlot = i;
            }
        }
        StatText.parse(lines).forEach(found::putIfAbsent);
        if (found.size() == StatText.Stat.values().length || found.containsKey(StatText.Stat.SPREAD) && now - openedAt > FILL_MS) {
            finish(mc);
        } else if (step == Step.MENU && page != null && now - openedAt > 600) {
            mc.gameMode.handleContainerInput(menu.getMenu().containerId, pageSlot, 0, ContainerInput.PICKUP, mc.player);
            enter(mc, Step.MENU_PAGE, null, now);
        } else if (now - openedAt > FILL_MS) {
            next(mc, now);
        }
        return running();
    }

    private void next(Minecraft mc, long now) {
        if (mc.gui.screen() != null) mc.player.closeContainer();
        if (step == Step.STATS && !found.containsKey(StatText.Stat.SPREAD)) enter(mc, Step.MENU, "sbmenu", now);
        else finish(mc);
    }

    private void finish(Minecraft mc) {
        step = Step.IDLE;
        if (mc.gui.screen() instanceof AbstractContainerScreen<?>) mc.player.closeContainer();
        if (Config.spreadAuto && found.containsKey(StatText.Stat.SPREAD)) Config.spread = found.get(StatText.Stat.SPREAD);
        if (Config.fortuneAuto && found.containsKey(StatText.Stat.FORTUNE)) Config.fortune = found.get(StatText.Stat.FORTUNE);
        if (Config.speedAuto && found.containsKey(StatText.Stat.SPEED)) Config.speed = found.get(StatText.Stat.SPEED);
        if (found.isEmpty()) result = "could not read them, using the last values";
        else {
            List<String> parts = new ArrayList<>();
            found.forEach((s, v) -> parts.add(s.label + " " + String.format("%,.0f", v)));
            result = String.join(", ", parts);
        }
        Chat.msg("Stats: " + result + ".");
        Config.save();
    }
}
