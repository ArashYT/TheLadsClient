package com.thelads.core.v1_21_11.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.thelads.core.v1_21_11.feature.NativeOldAnimations;
import net.minecraft.client.renderer.ItemInHandRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 1.7 Animations, No attack-cooldown dip in tick (the first-person placement itself is in LegacySwingMixin). */
@Mixin(ItemInHandRenderer.class)
public class OldAnimationsHandMixin {
    @ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getItemSwapScale(F)F"), require = 1)
    private float lads$noCooldownDip(float scale) {
        // Legacy Swing keeps the item up too (LegacySwingMixin holds its other hooks).
        return com.thelads.core.v1_21_11.feature.NativeQualityOfLife.enabled("LegacySwing") ? 1 : NativeOldAnimations.equipScale(scale);
    }
}
