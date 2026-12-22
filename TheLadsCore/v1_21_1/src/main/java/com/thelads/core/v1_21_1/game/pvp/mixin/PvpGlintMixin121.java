package com.thelads.core.v1_21_1.game.pvp.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.thelads.core.v1_21_1.game.pvp.PvpVisuals121;
import net.minecraft.client.renderer.RenderStateShard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Glint Colorizer: every glint render type (items, armour, entities) sets up its texture scroll here, right before its draw: the
 * draw gets the colour (the shader colour, the glint shader's ColorModulator) and the scroll the module's speed.
 */
@Mixin(RenderStateShard.class)
public class PvpGlintMixin121 {
    @Inject(method = "setupGlintTexturing", at = @At("TAIL"))
    private static void lads$tint(float scale, CallbackInfo ci) {
        PvpVisuals121.tintGlint();
    }

    @ModifyExpressionValue(method = "setupGlintTexturing", at = @At(value = "INVOKE", target = "Lnet/minecraft/Util;getMillis()J"))
    private static long lads$speed(long millis) {
        return PvpVisuals121.glintMillis(millis);
    }
}
