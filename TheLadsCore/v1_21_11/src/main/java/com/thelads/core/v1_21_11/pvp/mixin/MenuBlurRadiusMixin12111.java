package com.thelads.core.v1_21_11.pvp.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.thelads.core.v1_21_11.pvp.PvpVisuals12111;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Menu Blur on 26.x: while the module is on in a world, vanilla's menu blur uses its Blur Strength as the radius. */
@Mixin(GameRenderer.class)
public abstract class MenuBlurRadiusMixin12111 {
    @ModifyExpressionValue(method = "render(Lnet/minecraft/client/DeltaTracker;Z)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Options;getMenuBackgroundBlurriness()I"))
    private int lads$blurStrength(int vanilla) {
        return PvpVisuals12111.blurStrength(vanilla);
    }
}
