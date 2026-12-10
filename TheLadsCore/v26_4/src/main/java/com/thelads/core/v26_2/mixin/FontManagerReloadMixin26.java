package com.thelads.core.v26_2.mixin;

import com.thelads.core.client.pack.PackAssetMask;
import com.thelads.core.perf.FontWidthCache;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.client.gui.font.AtlasGlyphProvider;
import net.minecraft.client.gui.font.FontManager;
import net.minecraft.client.resources.model.sprite.AtlasManager;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Skips redundant font-provider loading and glyph baking in {@link FontManager} during a
 * pack-switch or server-pack reload when no {@code font/} or {@code textures/font/} assets
 * and no other textures changed (bitmap providers may reference any texture path), while still refreshing {@code atlasProviders} against {@link AtlasManager}.
 *
 * <p>Kill switch: {@code -Dlads.packAssetMask=false}.
 */
@Mixin(FontManager.class)
public abstract class FontManagerReloadMixin26 {
    @Shadow @Final private AtlasManager atlasManager;
    @Shadow @Final private Map<Identifier, AtlasGlyphProvider> atlasProviders;

    @Unique private boolean lads$initialized = false;

    @Inject(method = "apply", at = @At("RETURN"))
    private void ladsMarkFontInitialized(CallbackInfo ci) {
        this.lads$initialized = true;
        FontWidthCache.clear();
    }

    @Inject(method = "reload", at = @At("HEAD"), cancellable = true)
    private void ladsSkipUnchangedFontReload(
            PreparableReloadListener.SharedState sharedState,
            Executor prepareExecutor,
            PreparableReloadListener.PreparationBarrier barrier,
            Executor applyExecutor,
            CallbackInfoReturnable<CompletableFuture<Void>> cir) {
        if (this.lads$initialized && PackAssetMask.shouldSkipFonts() && PackAssetMask.shouldSkipTextures()) {
            cir.setReturnValue(barrier.wait(null).thenRunAsync(() -> {
                this.atlasProviders.clear();
                this.atlasManager.forEach((id, atlas) -> this.atlasProviders.put(id, new AtlasGlyphProvider(atlas)));
            }, applyExecutor));
        }
    }
}
