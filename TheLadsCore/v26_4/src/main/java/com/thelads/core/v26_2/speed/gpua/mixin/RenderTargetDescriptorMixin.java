package com.thelads.core.v26_2.speed.gpua.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.resource.RenderTargetDescriptor;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.gpua.CleanMask;
import org.joml.Vector4fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** See {@link CleanMask}. */
@SpeedMixin(feature = "gpu.cleanMask")
@Mixin(RenderTargetDescriptor.class)
public abstract class RenderTargetDescriptorMixin {
    @WrapOperation(
            method = "prepare(Lcom/mojang/blaze3d/pipeline/RenderTarget;)V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/commands/CommandEncoder;clearColorTexture(Lcom/mojang/renderpearl/api/textures/GpuTexture;Lorg/joml/Vector4fc;)V"))
    private void lads$speed$gpua$keepClean(CommandEncoder encoder, GpuTexture texture, Vector4fc color, Operation<Void> original) {
        if (CleanMask.isClean(texture, color)) return;
        original.call(encoder, texture, color);
        CleanMask.cleared(texture, color); // after the call, which itself reports a write
    }
}
