package com.thelads.core.v26_2.speed.ui.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.ui.ShotWork;
import java.util.function.Consumer;
import net.minecraft.client.Screenshot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Swaps the read-back task of a screenshot for {@link ShotWork}'s. */
@SpeedMixin(feature = "ui.shotWork")
@Mixin(Screenshot.class)
public abstract class ShotWorkMixin {
    @WrapOperation(method = "takeScreenshot(Lcom/mojang/blaze3d/pipeline/RenderTarget;ILjava/util/function/Consumer;)V",
        at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;queueFencedTask(Ljava/lang/Runnable;)V"))
    private static void lads$speed$ui$readOffThread(Runnable read, Operation<Void> queue, @Local(argsOnly = true) RenderTarget target,
                                                    @Local(argsOnly = true) int shrink, @Local(argsOnly = true) Consumer<NativeImage> then,
                                                    @Local GpuBuffer copy) {
        queue.call(ShotWork.task(read, copy, target, shrink, then));
    }
}
