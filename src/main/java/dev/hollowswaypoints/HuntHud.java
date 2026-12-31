package dev.hollowswaypoints;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.effect.MobEffectInstance;

final class HuntHud {
    private static final int MARGIN = 6;
    private static final int PADDING = 3;
    private static final int LINE_HEIGHT = 11;
    private static final int EFFECT_ROW = 26;
    private static final int BACKGROUND = Integer.MIN_VALUE;
    private static final int DONE = 0xFF55FF55;
    private static final int MISSING = -1;

    private HuntHud() {
    }

    static void draw(GuiGraphicsExtractor graphics, Config config, LobbyHunt hunt) {
        Minecraft client = Minecraft.getInstance();
        if (!config.hud || !config.hasGoal() || client.getDebugOverlay().showDebugScreen()) {
            return;
        }
        boolean right = config.counterPosition == Config.Corner.TOP_RIGHT;
        int y = MARGIN + (right ? effectsHeight(client) : 0);
        if (config.goalGuardians > 0) {
            line(client, graphics, right, y, "Key Guardian", hunt.guardians(), config.goalGuardians);
            y += LINE_HEIGHT;
        }

        if (config.goalCorleones > 0) {
            line(client, graphics, right, y, "Corleone", hunt.corleones(), config.goalCorleones);
        }
    }

    private static int effectsHeight(Minecraft client) {
        int rows = 0;
        if (client.player == null) {
            return 0;
        } else {
            for (MobEffectInstance effect : client.player.getActiveEffects()) {
                if (effect.showIcon()) {
                    rows = Math.max(rows, effect.getEffect().value().isBeneficial() ? 1 : 2);
                }
            }

            return rows * EFFECT_ROW;
        }
    }

    private static void line(Minecraft client, GuiGraphicsExtractor graphics, boolean right, int y, String name, int count, int goal) {
        String text = name + " " + count + "/" + goal;
        int width = client.font.width(text);
        int x = right ? graphics.guiWidth() - MARGIN - width : MARGIN;
        graphics.fill(x - PADDING, y - 2, x + width + PADDING, y + LINE_HEIGHT - 2, BACKGROUND);
        graphics.text(client.font, text, x, y, count >= goal ? DONE : MISSING);
    }
}
