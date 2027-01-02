package com.thelads.core.v26_2.speed.gui.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.gui.KeptPieces;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.minecraft.client.renderer.state.gui.ColoredRectangleRenderState;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Every picture and rectangle of the GUI ends in one of these two constructors, with its final colour, place and clip. The
 * one made for an earlier frame is added again when nothing about it changed; how it is added stays the game's own code.
 */
@SpeedMixin(feature = "gui.spriteBatch", rivals = {"immediatelyfast", "exordium"})
@Mixin(GuiGraphicsExtractor.class)
abstract class GuiPieceReuseMixin {
    @WrapOperation(
        method = "innerBlit(Lnet/minecraft/client/gui/GuiPipeline;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Lcom/mojang/renderpearl/api/textures/GpuSampler;IIIIFFFFI)V",
        at = @At(value = "NEW", target = "(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/client/gui/render/TextureSetup;Lorg/joml/Matrix3x2f;IIIIFFFFILnet/minecraft/client/gui/navigation/ScreenRectangle;)Lnet/minecraft/client/renderer/state/gui/BlitRenderState;"))
    private BlitRenderState lads$speed$gui$picture(
        GuiPipeline pipeline, TextureSetup textures, Matrix3x2f pose, int x0, int y0, int x1, int y1,
        float u0, float u1, float v0, float v1, int color, ScreenRectangle scissor, Operation<BlitRenderState> original
    ) {
        boolean on = SpeedFeature.GUI_SPRITE_BATCH.on() && com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread();
        if (on) {
            try {
                BlitRenderState kept = KeptPieces.picture(pipeline, textures, pose, x0, y0, x1, y1, u0, u1, v0, v1, color, scissor);
                if (kept != null) return kept;
            } catch (Throwable t) {
                SpeedFeature.fail(SpeedFeature.GUI_SPRITE_BATCH, t);
                on = false;
            }
        }
        BlitRenderState made = original.call(pipeline, textures, pose, x0, y0, x1, y1, u0, u1, v0, v1, color, scissor);
        if (on) {
            try {
                KeptPieces.keep(made);
            } catch (Throwable t) {
                SpeedFeature.fail(SpeedFeature.GUI_SPRITE_BATCH, t);
            }
        }
        return made;
    }

    @WrapOperation(
        method = "innerFill(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/client/gui/render/TextureSetup;IIIIILjava/lang/Integer;)V",
        at = @At(value = "NEW", target = "(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/client/gui/render/TextureSetup;Lorg/joml/Matrix3x2fc;IIIIIILnet/minecraft/client/gui/navigation/ScreenRectangle;)Lnet/minecraft/client/renderer/state/gui/ColoredRectangleRenderState;"))
    private ColoredRectangleRenderState lads$speed$gui$rectangle(
        GuiPipeline pipeline, TextureSetup textures, Matrix3x2fc pose, int x0, int y0, int x1, int y1,
        int top, int bottom, ScreenRectangle scissor, Operation<ColoredRectangleRenderState> original
    ) {
        boolean on = SpeedFeature.GUI_SPRITE_BATCH.on() && com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread();
        if (on) {
            try {
                ColoredRectangleRenderState kept = KeptPieces.rectangle(pipeline, textures, pose, x0, y0, x1, y1, top, bottom, scissor);
                if (kept != null) return kept;
            } catch (Throwable t) {
                SpeedFeature.fail(SpeedFeature.GUI_SPRITE_BATCH, t);
                on = false;
            }
        }
        ColoredRectangleRenderState made = original.call(pipeline, textures, pose, x0, y0, x1, y1, top, bottom, scissor);
        if (on) {
            try {
                KeptPieces.keep(made);
            } catch (Throwable t) {
                SpeedFeature.fail(SpeedFeature.GUI_SPRITE_BATCH, t);
            }
        }
        return made;
    }
}
