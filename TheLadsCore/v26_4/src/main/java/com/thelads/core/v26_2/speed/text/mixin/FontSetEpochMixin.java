package com.thelads.core.v26_2.speed.text.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.text.GlyphEpoch;
import net.minecraft.client.gui.font.FontSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** See {@link GlyphEpoch}. */
@SpeedMixin(feature = "text.layout", rivals = {"caxton", "modernui"})
@Mixin(FontSet.class)
public abstract class FontSetEpochMixin {
    @Inject(method = "resetTextures()V", at = @At("HEAD"))
    private void lads$speed$text$glyphsReset(CallbackInfo ci) {
        GlyphEpoch.bump();
    }

    @Inject(method = "close()V", at = @At("HEAD"))
    private void lads$speed$text$glyphsClosed(CallbackInfo ci) {
        GlyphEpoch.bump();
    }
}
