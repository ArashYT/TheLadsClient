package com.thelads.core.v1_21_1.mixin;

import com.thelads.core.perf.FastClose;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.LevelLoadStatusManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells the open loading screen that the server's loading packets are in. levelReady() stays vanilla. See {@link FastClose}. */
@Mixin(LevelLoadStatusManager.class)
public abstract class LevelLoadStatusFastCloseMixin {
    @Inject(method = "loadingPacketsReceived", at = @At("RETURN"), require = 1)
    private void lads$fastClosePacketsReceived(CallbackInfo ci) {
        if (Minecraft.getInstance().screen instanceof FastClose.Waiting screen) screen.lads$markLevelPacketsReceived();
    }
}
