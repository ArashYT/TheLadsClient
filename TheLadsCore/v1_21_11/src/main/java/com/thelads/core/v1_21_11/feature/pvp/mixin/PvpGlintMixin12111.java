package com.thelads.core.v1_21_11.feature.pvp.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.thelads.core.v1_21_11.feature.pvp.PvpVisuals12111;
import net.minecraft.client.renderer.DynamicGpuData;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.TextureTransform;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Glint Colorizer: a render type writes its transforms (model view, texture scroll) right before it draws; a glint one (its texture
 * transform is a glint scroll) gets the module's colour as the glint shader's ColorModulator, which RenderType leaves white.
 */
@Mixin(RenderType.class)
public class PvpGlintMixin12111 {
    @WrapOperation(method = "writeDynamicTransforms", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/rendertype/TextureTransform;createMatrix()Lorg/joml/Matrix4f;"))
    private Matrix4f lads$glintScroll(TextureTransform transform, Operation<Matrix4f> original) {
        PvpVisuals12111.glintNow = PvpVisuals12111.isGlint(transform);
        return original.call(transform);
    }

    @WrapOperation(method = "writeDynamicTransforms", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/DynamicGpuData;"
        + "writeTransform(Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"))
    private GpuBufferSlice lads$glintColor(DynamicGpuData data, Matrix4f modelView, Matrix4f texture, Operation<GpuBufferSlice> original) {
        if (!PvpVisuals12111.glintNow) return original.call(data, modelView, texture);
        PvpVisuals12111.glintNow = false;
        return data.writeTransform(modelView, PvpVisuals12111.GLINT_COLOR, PvpVisuals12111.NO_OFFSET, texture);
    }
}
