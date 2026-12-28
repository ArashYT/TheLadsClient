package com.thelads.core.v1_21_11.mixin;

import com.thelads.core.perf.FastClose;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Remembers that the server's loading packets are in, for LevelLoadingScreen's drawing only. isLevelReady() stays vanilla. See {@link FastClose}. */
@Mixin(LevelLoadTracker.class)
public abstract class LevelLoadTrackerFastCloseMixin implements FastClose.Tracker {
    @Unique
    private boolean lads$packetsReceived;

    @Inject(method = "startClientLoad", at = @At("HEAD"), require = 1)
    private void lads$resetPacketsReceived(LocalPlayer player, ClientLevel level, LevelRenderer levelRenderer, CallbackInfo ci) {
        this.lads$packetsReceived = false;
    }

    @Inject(method = "loadingPacketsReceived", at = @At("RETURN"), require = 1)
    private void lads$markPacketsReceived(CallbackInfo ci) {
        this.lads$packetsReceived = true;
    }

    @Override
    public boolean lads$levelPacketsReceived() {
        return this.lads$packetsReceived;
    }
}
