package com.thelads.core.v26_2.speed.gpua.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.frontend.FrontendCommandEncoder;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.gpua.CleanMask;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Tells {@link CleanMask} about every way to write into a colour texture, on OpenGL and Vulkan. */
@SpeedMixin(feature = "gpu.cleanMask")
@Mixin(FrontendCommandEncoder.class)
public abstract class FrontendCommandEncoderMixin {
    @Inject(
            method = "createRenderPass(Lcom/mojang/renderpearl/api/commands/RenderPassDescriptor;)Lcom/mojang/renderpearl/api/commands/RenderPass;",
            at = @At("HEAD"))
    private void lads$speed$gpua$drawn(RenderPassDescriptor descriptor, CallbackInfoReturnable<RenderPass> cir) {
        CleanMask.drawn(descriptor.attachments());
    }

    /** The colour texture is the first texture argument of all four. */
    @Inject(method = {"clearColorTexture", "clearColorAndDepthTextures", "writeToTexture", "copyBufferToTexture"}, at = @At("HEAD"))
    private void lads$speed$gpua$written(CallbackInfo ci, @Local(argsOnly = true, ordinal = 0) GpuTexture destination) {
        CleanMask.written(destination);
    }

    @Inject(method = "copyTextureToTexture", at = @At("HEAD"))
    private void lads$speed$gpua$copied(CallbackInfo ci, @Local(argsOnly = true, ordinal = 1) GpuTexture destination) {
        CleanMask.written(destination);
    }
}
