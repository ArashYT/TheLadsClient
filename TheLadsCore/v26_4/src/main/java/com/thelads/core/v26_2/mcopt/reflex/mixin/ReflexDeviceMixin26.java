package com.thelads.core.v26_2.mcopt.reflex.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.backend.vulkan.VulkanBackend;
import com.mojang.renderpearl.backend.vulkan.VulkanPhysicalDevice;
import com.mojang.renderpearl.backend.vulkan.init.FeatureSet;
import com.thelads.core.v26_2.mcopt.reflex.Reflex;
import org.lwjgl.vulkan.VkDevice;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A driver that lists the extensions but refuses them gets a second try without them, instead of the fall back to OpenGL. */
@Mixin(VulkanBackend.class)
public class ReflexDeviceMixin26 {
    @WrapOperation(
        method = "createDevice(Ljava/lang/String;ILcom/mojang/renderpearl/api/device/GpuDebugOptions;)Lcom/mojang/renderpearl/api/device/GpuDevice;",
        at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/backend/vulkan/VulkanBackend;createDevice(Lcom/mojang/renderpearl/backend/vulkan/init/FeatureSet;Lcom/mojang/renderpearl/backend/vulkan/VulkanPhysicalDevice;)Lorg/lwjgl/vulkan/VkDevice;"))
    private VkDevice lads$reflexDevice(FeatureSet enabled, VulkanPhysicalDevice physicalDevice, Operation<VkDevice> original) {
        try {
            return original.call(enabled, physicalDevice);
        } catch (Throwable t) {
            FeatureSet plain = Reflex.withoutOurs(enabled);
            if (plain == null) throw t;
            return original.call(plain, physicalDevice);
        }
    }
}
