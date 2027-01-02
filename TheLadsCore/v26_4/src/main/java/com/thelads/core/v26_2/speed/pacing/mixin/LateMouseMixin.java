package com.thelads.core.v26_2.speed.pacing.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.api.device.GpuSurface;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.pacing.MouseTiming;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** With VSync the game reads the mouse, waits here for the screen, and only then sets the camera. */
@SpeedMixin(feature = "pacing.mouseLate", rivals = {"ixeris"})
@Mixin(Minecraft.class)
abstract class LateMouseMixin {
    @WrapOperation(method = "renderFrame", at = @At(value = "INVOKE",
        target = "Lcom/mojang/renderpearl/api/device/GpuSurface;acquireNextTexture()V"))
    private void lads$speed$pacing$lateMouse(GpuSurface surface, Operation<Void> original) {
        long from = System.nanoTime();
        original.call(surface); // its exception is the game's to handle
        MouseTiming.screenReady((Minecraft) (Object) this, System.nanoTime() - from);
    }
}
