package com.nablzz.addons.mixin;

import com.nablzz.addons.mudworm.SpotScanner;
import com.nablzz.addons.mushroom.MushroomTracker;
import com.nablzz.addons.safety.PacketWatch;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Particle packets for the mushroom and mudworm scanners, and before/after of the packets the safety section watches.
 * The packet handlers are entered twice (network thread, then client thread); PacketWatch only looks at the second time.
 */
@Mixin(ClientPacketListener.class)
public class ClientPacketListenerMixin {
    @Inject(method = "handleParticleEvent", at = @At("HEAD"))
    private void glowingmushroom$onParticle(ClientboundLevelParticlesPacket packet, CallbackInfo ci) {
        MushroomTracker.offer(packet);
    }

    @Inject(method = "handleParticleEvent", at = @At("RETURN"))
    private void nablzz$mudwormParticle(ClientboundLevelParticlesPacket packet, CallbackInfo ci) {
        SpotScanner.onParticle(packet);
    }

    @Inject(method = {"handleMovePlayer", "handleRotatePlayer"}, at = @At("HEAD"), require = 2)
    private void nablzz$beforeMove(CallbackInfo ci) {
        PacketWatch.beforeMove();
    }

    @Inject(method = {"handleMovePlayer", "handleRotatePlayer"}, at = @At("RETURN"), require = 2)
    private void nablzz$afterMove(CallbackInfo ci) {
        PacketWatch.afterMove();
    }

    @Inject(method = "handleSetHeldSlot", at = @At("HEAD"))
    private void nablzz$beforeSlot(CallbackInfo ci) {
        PacketWatch.beforeSlot();
    }

    @Inject(method = "handleSetHeldSlot", at = @At("RETURN"))
    private void nablzz$afterSlot(CallbackInfo ci) {
        PacketWatch.afterSlot();
    }

    @Inject(method = "handleOpenScreen", at = @At("HEAD"))
    private void nablzz$openScreen(CallbackInfo ci) {
        PacketWatch.openScreen();
    }
}
