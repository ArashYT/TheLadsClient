package com.thelads.core.v26_2.mixin;

import com.thelads.core.client.pack.PackAssetMask;
import com.thelads.core.perf.FontWidthCache;
import net.minecraft.client.resources.language.LanguageManager;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Skips redundant {@code lang/*.json} reloading in {@link LanguageManager} during a pack-switch
 * or server-pack reload when no language files changed.
 *
 * <p>Kill switch: {@code -Dlads.packAssetMask=false}.
 */
@Mixin(LanguageManager.class)
public abstract class LanguageManagerReloadMixin26 {
    @Unique private boolean lads$initialized = false;

    @Inject(method = "onResourceManagerReload", at = @At("HEAD"), cancellable = true)
    private void ladsSkipUnchangedLanguageReload(ResourceManager resourceManager, CallbackInfo ci) {
        if (this.lads$initialized && PackAssetMask.shouldSkipLang()) {
            ci.cancel();
        }
    }

    @Inject(method = "onResourceManagerReload", at = @At("RETURN"))
    private void ladsMarkLanguageInitialized(ResourceManager resourceManager, CallbackInfo ci) {
        this.lads$initialized = true;
        FontWidthCache.clear();
    }
}
