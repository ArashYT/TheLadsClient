package com.thelads.core.v26_2.speed.gpub.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.renderpearl.api.device.GpuSurface;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuSurface;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.perf.speed.gpub.SpareImages;
import com.thelads.core.v26_2.speed.SpeedMixin;
import org.lwjgl.vulkan.VkSurfaceCapabilitiesKHR;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * gpu.spareImages: without VSync the screen gets two more pictures, so one is free when the game wants to draw. With VSync more
 * pictures would only add delay, so vanilla's number stays. Takes effect when the window's pictures are next made.
 */
@SpeedMixin(feature = "gpu.spareImages", rivals = {"vulkanmod"})
@Mixin(VulkanGpuSurface.class)
public abstract class SpareImagesMixin {
    @WrapOperation(method = "configure", at = @At(value = "INVOKE", target = "Ljava/lang/Math;max(II)I"))
    private int lads$speed$gpub$count(
        int usual, int least, Operation<Integer> original,
        @Local(argsOnly = true) GpuSurface.Configuration config, @Local VkSurfaceCapabilitiesKHR limits
    ) {
        int vanilla = original.call(usual, least);
        if (!SpeedFeature.GPU_SPARE_IMAGES.on()) return vanilla;
        try {
            GpuSurface.PresentMode mode = config.presentMode();
            boolean noVsync = mode == GpuSurface.PresentMode.IMMEDIATE || mode == GpuSurface.PresentMode.MAILBOX;
            return noVsync ? SpareImages.count(vanilla, limits.maxImageCount()) : vanilla;
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.GPU_SPARE_IMAGES, t);
            return vanilla;
        }
    }
}
