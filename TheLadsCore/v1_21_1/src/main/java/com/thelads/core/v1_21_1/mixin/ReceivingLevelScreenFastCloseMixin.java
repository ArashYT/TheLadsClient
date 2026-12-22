package com.thelads.core.v1_21_1.mixin;

import net.minecraft.client.multiplayer.LevelLoadStatusManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Fast-closes ReceivingLevelScreen as soon as the server's position/loading packets have been received,
 * avoiding waiting for local chunk meshing when joining void lobbies, servers, or portals. 1.21.1 asks this class.
 */
@Mixin(LevelLoadStatusManager.class)
public abstract class ReceivingLevelScreenFastCloseMixin {
    @Unique private boolean lads$packetsReceived;

    @Inject(method = "loadingPacketsReceived", at = @At("HEAD"), require = 1)
    private void lads$received(CallbackInfo ci) {
        lads$packetsReceived = true;
    }

    @Inject(method = "levelReady", at = @At("HEAD"), cancellable = true, require = 1)
    private void lads$ready(CallbackInfoReturnable<Boolean> cir) {
        if (lads$packetsReceived) cir.setReturnValue(true);
    }
}
