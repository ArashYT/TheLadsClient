package com.thelads.core.v1_21_11.pvp.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.thelads.core.v1_21_11.pvp.CustomSky12111;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.world.level.MoonPhase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Custom Skies: the packs' sky layers are drawn right before the sun, moon and stars. */
@Mixin(SkyRenderer.class)
public abstract class CustomSkyMixin12111 {
    @Inject(method = "renderSunMoonAndStars", at = @At("HEAD"))
    private void lads$customSky(PoseStack pose, float sunAngle, float moonAngle, float starAngle, MoonPhase phase,
            float rainBrightness, float starBrightness, CallbackInfo callback) {
        CustomSky12111.render(sunAngle);
    }
}
