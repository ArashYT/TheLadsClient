package com.thelads.core.v26_2.speed.gpub.mixin;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanRenderPass;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.gpub.VulkanStops;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** gpu.stops: tells the ledger what a pass reads. A pass that never said it is watched counts as unknown. */
@SpeedMixin(feature = "gpu.stops", rivals = {"sodium", "embeddium", "iris", "oculus", "vulkanmod", "canvas", "nvidium"})
@Mixin(VulkanRenderPass.class)
public abstract class PassBindingsMixin {
    @Shadow @Final private VulkanCommandEncoder encoder;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void lads$speed$gpub$begins(CallbackInfo ci) {
        VulkanStops.passBegins(this.encoder);
    }

    @Inject(method = "setUniform", at = @At("HEAD"))
    private void lads$speed$gpub$uniform(int index, Object value, CallbackInfo ci) {
        VulkanStops.bound(this.encoder, value);
    }

    @Inject(method = "setVertexBuffer", at = @At("HEAD"))
    private void lads$speed$gpub$vertices(int slot, GpuBufferSlice buffer, CallbackInfo ci) {
        VulkanStops.bound(this.encoder, buffer);
    }

    @Inject(method = "setIndexBuffer", at = @At("HEAD"))
    private void lads$speed$gpub$indices(GpuBuffer buffer, IndexType type, CallbackInfo ci) {
        VulkanStops.bound(this.encoder, buffer);
    }

    @Inject(method = {"drawIndexedIndirect", "drawIndirect"}, at = @At("HEAD"))
    private void lads$speed$gpub$drawList(GpuBufferSlice commands, int drawCount, CallbackInfo ci) {
        VulkanStops.bound(this.encoder, commands);
    }
}
