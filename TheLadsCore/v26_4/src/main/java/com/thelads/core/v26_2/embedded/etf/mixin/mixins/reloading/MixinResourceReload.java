package com.thelads.core.v26_2.embedded.etf.mixin.mixins.reloading;

import com.thelads.core.client.pack.PackAssetMask;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.thelads.core.v26_2.embedded.etf.features.ETFManager;
import com.thelads.core.v26_2.embedded.etf.utils.ETFUtils2;

@Mixin(Minecraft.class)
public abstract class MixinResourceReload {
    @Unique private static boolean lads$etfInitialized = false;

    @Inject(method = "onResourceLoadFinished", at = @At("HEAD"))
    private void etf$injected(CallbackInfo ci) {
        if (lads$etfInitialized && PackAssetMask.shouldSkipCemRandomEntities()) {
            return;
        }
        ETFUtils2.logMessage("reloading ETF data.");
        ETFManager.resetInstance();
        lads$etfInitialized = true;
    }
}

