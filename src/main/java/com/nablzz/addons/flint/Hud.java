package com.nablzz.addons.flint;

import com.nablzz.addons.NablzzScreen;
import com.nablzz.addons.Ui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.List;

/** Status panel. */
final class Hud {
    private Hud() {}

    static void render(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        Macro m = Macro.INSTANCE;
        if (!Config.hud || mc.player == null || mc.gui.hud.isHidden() || mc.gui.screen() instanceof NablzzScreen || !m.running() && m.ranMs() == 0) return;
        double hours = m.ranMs() / 3_600_000.0;
        int flint = m.flintMined(), left = m.flintLeft(mc.player);
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[]{"Time", clock(m.ranMs())});
        rows.add(new String[]{"Flint", String.format("~%,d", flint) + (hours > 0.015 ? String.format("  (%,d/h)", (int) (flint / hours)) : "")});
        rows.add(new String[]{"Left in lobby", left < 0 ? "-" : String.format("%,d", left)});
        rows.add(new String[]{"Players in mines", "" + m.players.inMines()});
        if (Config.sword) {
            int s = m.boost.secondsLeft(Time.millis());
            rows.add(new String[]{"Sword", s > 0 ? s + " s" : "-"});
        }

        String status = Ui.fit(m.status(), 190);
        int w = Math.max(130, Ui.tw(status) + 24);
        for (String[] r : rows) w = Math.max(w, Ui.tw(r[0]) + Ui.tw(r[1]) + 28);
        int h = 32 + rows.size() * 11;
        int x = (g.guiWidth() - w) * Math.clamp(Config.hudX, 0, 100) / 100, y = (g.guiHeight() - h) * Math.clamp(Config.hudY, 0, 100) / 100;
        Ui.alpha = 1f;
        Ui.rrb(g, x, y, w, h, 5, 0xE6101218, Ui.LINE);
        Ui.bold(g, "Flint Macro", x + 8, y + 6, Ui.TEXT);
        Ui.rr(g, x + w - 14, y + 7, 6, 6, 3, m.running() ? Ui.GOOD : Ui.BAD);
        Ui.text(g, status, x + 8, y + 17, m.running() ? Ui.mix(Ui.accent, 0xFFFFFFFF, 0.4f) : Ui.BAD);
        for (int i = 0; i < rows.size(); i++) {
            Ui.text(g, rows.get(i)[0], x + 8, y + 29 + i * 11, Ui.MUTED);
            Ui.textR(g, rows.get(i)[1], x + w - 8, y + 29 + i * 11, Ui.TEXT);
        }
    }

    static String clock(long ms) {
        long s = ms / 1000;
        return String.format("%02d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60);
    }
}
