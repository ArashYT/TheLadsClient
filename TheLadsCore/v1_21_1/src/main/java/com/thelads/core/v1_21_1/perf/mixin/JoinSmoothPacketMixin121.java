package com.thelads.core.v1_21_1.perf.mixin;

import com.thelads.core.v1_21_1.perf.JoinSmooth121;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Starts the client-side smooth-join pacing window on world login and dimension respawn.
 */
@Mixin(ClientPacketListener.class)
public abstract class JoinSmoothPacketMixin121 {
    @Inject(method = "handleLogin", at = @At("HEAD"), require = 1)
    private void lads$onLogin(ClientboundLoginPacket packet, CallbackInfo ci) {
        JoinSmooth121.onWorldJoin("login");
    }

    @Inject(method = "handleRespawn", at = @At("HEAD"), require = 1)
    private void lads$onRespawn(ClientboundRespawnPacket packet, CallbackInfo ci) {
        JoinSmooth121.onWorldJoin("respawn");
    }
}
