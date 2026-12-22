package com.thelads.core.v1_21_11.feature.pvp.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.thelads.core.v1_21_11.feature.pvp.PvpVisuals12111;
import net.minecraft.client.renderer.DynamicUniforms;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.TextureTransform;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3fc;
import org.joml.Vector4fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Glint Colorizer: a render type writes its transforms (model view, texture scroll) right before it draws; a glint one (its texture
 * transform is a glint scroll) gets the module's colour as the glint shader's ColorModulator, which RenderType leaves white.
 */
@Mixin(RenderType.class)
public class PvpGlintMixin12111 {
    @WrapOperation(method = "draw", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/rendertype/TextureTransform;getMatrix()Lorg/joml/Matrix4f;"))
    private Matrix4f lads$glintScroll(TextureTransform transform, Operation<Matrix4f> original) {
        PvpVisuals12111.glintNow = PvpVisuals12111.isGlint(transform);
        return original.call(transform);
    }

    @WrapOperation(method = "draw", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/DynamicUniforms;"
        + "writeTransform(Lorg/joml/Matrix4fc;Lorg/joml/Vector4fc;Lorg/joml/Vector3fc;Lorg/joml/Matrix4fc;)Lcom/mojang/blaze3d/buffers/GpuBufferSlice;"))
    private GpuBufferSlice lads$glintColor(DynamicUniforms uniforms, Matrix4fc modelView, Vector4fc color, Vector3fc offset, Matrix4fc texture,
                                           Operation<GpuBufferSlice> original) {
        if (PvpVisuals12111.glintNow) {
            PvpVisuals12111.glintNow = false;
            color = PvpVisuals12111.GLINT_COLOR;
        }
        return original.call(uniforms, modelView, color, offset, texture);
    }
}
