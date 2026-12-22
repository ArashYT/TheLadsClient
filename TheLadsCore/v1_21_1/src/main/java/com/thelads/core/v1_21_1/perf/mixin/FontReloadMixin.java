package com.thelads.core.v1_21_1.perf.mixin;

import com.thelads.core.perf.FontWidthCache;
import com.thelads.core.v1_21_1.adapter.GuiGraphicsLadsAdapter121;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.gui.font.FontManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Clears the global font-width cache whenever font resources are reloaded, or Force Unicode Font swaps the default font.
 */
@Mixin(FontManager.class)
public abstract class FontReloadMixin {
    @Inject(method = "reload", at = @At("RETURN"), require = 1)
    private void lads$clearFontCache(CallbackInfoReturnable<CompletableFuture<Void>> cir) {
        cir.getReturnValue().thenRun(FontWidthCache::clear);
    }

    /** Force Unicode Font and the Japanese variants (Minecraft.updateFontOptions) swap glyphs here, without a resource reload. */
    @Inject(method = "updateOptions", at = @At("RETURN"), require = 1)
    private void lads$clearOnOptions(net.minecraft.client.Options options, CallbackInfo ci) {
        FontWidthCache.clear();
        GuiGraphicsLadsAdapter121.invalidateMetrics();
    }
}
