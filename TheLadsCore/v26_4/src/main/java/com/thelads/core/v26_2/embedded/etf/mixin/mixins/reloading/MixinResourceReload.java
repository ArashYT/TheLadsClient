package com.thelads.core.v26_2.embedded.etf.mixin.mixins.reloading;

import com.thelads.core.client.pack.PackAssetMask;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.thelads.core.v26_2.embedded.etf.features.ETFManager;
import com.thelads.core.v26_2.embedded.etf.utils.ETFUtils2;

@Mixin(Minecraft.class)
public abstract class MixinResourceReload {
    @Unique private static boolean lads$etfInitialized = false;
    @Unique private static volatile boolean lads$etfSkippedReload = false;

    @Inject(
            method = "reloadResourcePacks(ZLnet/minecraft/client/GameLoadCookie;)Ljava/util/concurrent/CompletableFuture;",
            at = @At("HEAD"))
    private void etf$reloadStart(CallbackInfoReturnable<CompletableFuture<Void>> cir) {
        lads$etfSkippedReload = lads$etfInitialized && PackAssetMask.shouldSkipCemRandomEntities();
    }

    @Inject(method = "onResourceLoadFinished", at = @At("HEAD"))
    private void etf$injected(CallbackInfo ci) {
        if (lads$etfSkippedReload) {
            lads$etfSkippedReload = false;
            return;
        }
        lads$etfSkippedReload = false;
        ETFUtils2.logMessage("reloading ETF data.");
        ETFManager.resetInstance();
        lads$etfInitialized = true;
    }
}

