package com.thelads.core.v1_21_11.render.mixin;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.thelads.core.v1_21_11.render.ItemCull12111;
import net.minecraft.client.renderer.PerspectiveProjectionMatrixBuffer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** ProjectionCullMixin for the world's projection, which is handed in as a matrix. */
@Mixin(PerspectiveProjectionMatrixBuffer.class)
public abstract class LevelProjectionCullMixin {
    @Shadow @Final private GpuBuffer buffer;

    @Inject(method = "getBuffer", at = @At("HEAD"))
    private void lads$remember(Matrix4f projectionMatrix, CallbackInfoReturnable<GpuBufferSlice> cir) {
        ItemCull12111.uploaded(buffer, projectionMatrix);
    }
}
