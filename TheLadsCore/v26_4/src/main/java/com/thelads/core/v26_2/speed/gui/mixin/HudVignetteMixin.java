package com.thelads.core.v26_2.speed.gui.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.gui.PlainTint;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.Hud;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The vignette darkens each pixel by texture times colour (blend: nothing of its own, one minus its colour of what is there).
 * In full light the colour is exactly black: the whole screen would be drawn over without changing a pixel.
 */
@SpeedMixin(feature = "gui.vignetteSkip", rivals = {"immediatelyfast", "exordium", "iris", "oculus"})
@Mixin(Hud.class)
abstract class HudVignetteMixin {
    @WrapOperation(method = "extractVignette",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blit(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;IIFFIIIII)V"))
    private void lads$speed$gui$vignette(
        GuiGraphicsExtractor graphics, GuiPipeline pipeline, Identifier texture, int x, int y, float u, float v,
        int width, int height, int textureWidth, int textureHeight, int color, Operation<Void> original
    ) {
        if ((color & 0xFFFFFF) == 0 && pipeline == GuiPipeline.VIGNETTE && PlainTint.plain() && SpeedFeature.GUI_VIGNETTE_SKIP.on()) return;
        original.call(graphics, pipeline, texture, x, y, u, v, width, height, textureWidth, textureHeight, color);
    }
}
