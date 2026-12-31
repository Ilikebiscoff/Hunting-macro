package com.nablzz.addons.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import com.nablzz.addons.safety.Safety;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Sees every key pressed in the world, so the panic key works even when another key mapping uses the same key. */
@Mixin(KeyMapping.class)
public class KeyMappingMixin {
    @Inject(method = "click", at = @At("HEAD"))
    private static void nablzz$onClick(InputConstants.Key key, CallbackInfo ci) {
        Safety.onKey(key);
    }
}
