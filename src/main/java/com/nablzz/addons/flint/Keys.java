package com.nablzz.addons.flint;

import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;

/** Presses the game's own keys, so Minecraft handles everything exactly as if a person pressed them. */
final class Keys {
    private Keys() {}

    /** Holds or releases a key. Also right for keys the player set to "toggle", where a second press releases. */
    static void hold(KeyMapping k, boolean down) {
        if (k.isDown() == down) return;
        k.setDown(down);
        if (k.isDown() != down) k.setDown(true);
    }

    /** One short press. */
    static void tap(KeyMapping k) {
        KeyMapping.click(KeyMappingHelper.getBoundKeyOf(k));
    }

    static void attack(Options o, boolean down) {
        if (down && !o.keyAttack.isDown()) tap(o.keyAttack);
        hold(o.keyAttack, down);
    }

    static void stopWalking(Options o) {
        for (KeyMapping k : new KeyMapping[]{o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keySprint, o.keyShift}) hold(k, false);
    }

    static void releaseAll(Minecraft mc) {
        stopWalking(mc.options);
        hold(mc.options.keyAttack, false);
        hold(mc.options.keyUse, false);
    }

    /** Switches the hotbar with its number key, or directly when that key is not bound. */
    static void slot(Minecraft mc, int slot) {
        if (mc.player == null || mc.player.getInventory().getSelectedSlot() == slot) return;
        KeyMapping k = mc.options.keyHotbarSlots[slot];
        if (k.isUnbound()) mc.player.getInventory().setSelectedSlot(slot);
        else tap(k);
    }
}
