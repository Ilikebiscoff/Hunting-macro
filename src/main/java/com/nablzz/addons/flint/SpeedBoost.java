package com.nablzz.addons.flint;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Rogue Sword: +100 Speed for 30 seconds, 50 mana. Switches to it, right-clicks and switches back, using the real keys. */
final class SpeedBoost {
    private enum Step { NONE, DRAWN, USED }

    private static final Pattern MANA = Pattern.compile("([\\d,]+)/[\\d,]+✎");
    private static final long LASTS_MS = 30_000;
    private static final int MANA_COST = 50;

    private Step step = Step.NONE;
    private long stepAt, nextUse, activeUntil;
    private int mana = -1;
    private boolean told;
    int uses;

    void reset() {
        step = Step.NONE;
        nextUse = Time.millis() + 1500;
        told = false;
    }

    void onActionBar(String text) {
        Matcher m = MANA.matcher(text.replaceAll("§.", ""));
        if (m.find()) mana = Integer.parseInt(m.group(1).replace(",", ""));
    }

    int secondsLeft(long now) {
        return (int) Math.max(0, (activeUntil - now) / 1000);
    }

    String stats() {
        return "used " + uses + " times, mana " + (mana < 0 ? "unknown" : mana);
    }

    /** Returns true while the sword is in hand; digging waits. Only starts when {@code free}. */
    boolean tick(Minecraft mc, LocalPlayer p, boolean free, long now) {
        if (step == Step.NONE) {
            if (!Config.sword || !free || now < nextUse || mana >= 0 && mana < MANA_COST) return false;
            int slot = Items.find(p, Items.ROGUE_SWORD);
            if (slot < 0) {
                if (!told) Chat.msg("No Rogue Sword in your hotbar, walking without it.");
                told = true;
                nextUse = now + 60_000;
                return false;
            }
            Keys.attack(mc.options, false);
            Keys.slot(mc, slot);
            go(Step.DRAWN, now, 150);
            return true;
        }
        if (now < stepAt) return true;
        if (step == Step.DRAWN) {
            if (!Items.id(p.getMainHandItem()).equals(Items.ROGUE_SWORD)) { // the switch did not happen
                step = Step.NONE;
                nextUse = now + 3000;
                return false;
            }
            Keys.tap(mc.options.keyUse);
            uses++;
            activeUntil = now + LASTS_MS;
            nextUse = now + LASTS_MS;
            go(Step.USED, now, 200);
            return true;
        }
        int back = Items.shovel(p);
        if (back >= 0) Keys.slot(mc, back);
        step = Step.NONE;
        return false;
    }

    private void go(Step s, long now, int waitMs) {
        step = s;
        stepAt = now + waitMs;
    }
}
