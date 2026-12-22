package com.thelads.core.v1_21_11.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.thelads.core.modules.SurvivalTweaksModule;
import com.thelads.core.v1_21_11.feature.survivaltweaks.NativeSurvivalTweaks;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LightTexture.class)
public abstract class SurvivalLightmapBrightnessMixin {
    @ModifyExpressionValue(
            method = "updateLightTexture",
            at = @At(value = "INVOKE", target = "Ljava/lang/Double;floatValue()F", ordinal = 1), // 0 = darkness effect scale, 1 = gamma
            require = 1
    )
    private float lads$modifyDimensionBrightness(float original) {
        SurvivalTweaksModule mod = SurvivalTweaksModule.get();
        return NativeSurvivalTweaks.active() && mod != null ? mod.brightness(original) : original;
    }
}
