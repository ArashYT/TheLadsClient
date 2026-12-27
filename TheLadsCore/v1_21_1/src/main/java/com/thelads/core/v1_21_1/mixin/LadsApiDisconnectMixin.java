package com.thelads.core.v1_21_1.mixin;

import com.thelads.core.client.HypixelSafetyManager;
import com.thelads.core.client.ladsapi.LadsApiClient;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.DisconnectionDetails;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Disconnect in any phase drops the server's policy, and the transfer safety target unless a transfer is under way. */
@Mixin(ClientCommonPacketListenerImpl.class)
abstract class LadsApiDisconnectMixin {
    @Shadow protected boolean isTransferring;

    @Inject(method = "onDisconnect", at = @At("HEAD"), require = 1)
    private void lads$clearServerState(DisconnectionDetails details, CallbackInfo ci) {
        LadsApiClient.reset();
        com.thelads.core.client.worldedit.WorldEditCUI.clear();
        com.thelads.core.v1_21_1.perf.JoinSmooth121.onWorldLeave();
        if (!isTransferring) HypixelSafetyManager.clearTransferTarget();
    }
}
