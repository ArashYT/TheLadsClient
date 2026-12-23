package com.thelads.core.v1_21_11.mixin;
import com.thelads.core.v1_21_11.feature.NativeFeatures;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Slice;

@Mixin(LightTexture.class)
public class FullbrightMixin {
    @Shadow private boolean updateLightTexture;

    /** A Fullbright change rebuilds the lightmap in this frame (see NativeFeatures.gammaChanged), not at the next tick that runs. */
    @Inject(method = "updateLightTexture(F)V", at = @At("HEAD"), require = 1)
    private void ladsGammaChanged(float partialTick, CallbackInfo ci) {
        if (NativeFeatures.gammaChanged()) updateLightTexture = true;
    }

    @Redirect(method = "updateLightTexture(F)V",
        slice = @Slice(from = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Options;gamma()Lnet/minecraft/client/OptionInstance;")),
        at = @At(value = "INVOKE", target = "Ljava/lang/Double;floatValue()F", ordinal = 0), require = 1)
    private float ladsLightmapGamma(Double gamma) { return NativeFeatures.gamma(gamma.floatValue()); }

    /**
     * Fullbright's Brightness lifts the lightmap the way night vision does (26.x: NativeFeatures.applyFullbright on the lightmap
     * state). Here the factor goes straight into the lightmap uniform: the fourth float is NightVisionFactor.
     */
    @org.spongepowered.asm.mixin.injection.ModifyArg(method = "updateLightTexture(F)V",
        at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/buffers/Std140Builder;putFloat(F)Lcom/mojang/blaze3d/buffers/Std140Builder;", ordinal = 3), require = 1)
    private float ladsApplyFullbright(float nightVision) {
        float factor = NativeFeatures.fullbrightFactor();
        return factor > 0 ? Math.max(nightVision, factor) : nightVision;
    }
}
