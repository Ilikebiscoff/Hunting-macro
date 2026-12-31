package com.nablzz.addons.mixin;

import com.nablzz.addons.safety.Safety;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Key mappings do nothing while a screen is open, so the panic key is picked up here. */
@Mixin(Screen.class)
public class ScreenMixin {
    @Inject(method = "keyPressed", at = @At("HEAD"))
    private void nablzz$onKeyPressed(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        Safety.onScreenKey((Screen) (Object) this, event);
    }
}
