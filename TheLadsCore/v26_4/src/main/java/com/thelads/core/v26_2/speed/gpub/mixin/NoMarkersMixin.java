package com.thelads.core.v26_2.speed.gpub.mixin;

import com.mojang.renderpearl.backend.vulkan.checkpoints.CheckpointExtension;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import java.util.function.Supplier;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** gpu.noMarkers: no progress marker at both ends of every pass. Only the crash report after a lost graphics card reads them. */
@SpeedMixin(feature = "gpu.noMarkers", rivals = {"vulkanmod"})
@Mixin(targets = "com.mojang.renderpearl.backend.vulkan.checkpoints.AbstractCheckpointStorage")
public abstract class NoMarkersMixin {
    @Inject(
        method = "recordCheckpoint(Lorg/lwjgl/vulkan/VkCommandBuffer;Lcom/mojang/renderpearl/backend/vulkan/checkpoints/CheckpointExtension$CheckpointType;Ljava/util/function/Supplier;)V",
        at = @At("HEAD"), cancellable = true)
    private void lads$speed$gpub$skip(VkCommandBuffer list, CheckpointExtension.CheckpointType type, Supplier<String> label, CallbackInfo ci) {
        if (SpeedFeature.GPU_NO_MARKERS.on()) ci.cancel();
    }
}
