package com.thelads.core.v26_2.speed.gpua.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A vertex array keeps its vertex buffers, and only this method changes those of the game's arrays: the same buffer at the same
 * offset is not attached again. Kept by buffer object, because OpenGL hands out the number of a deleted buffer again. The stride
 * never changes. Recorded while switched off too, so switching on never meets old data.
 */
@SpeedMixin(feature = "gl.lean")
@Mixin(targets = "com.mojang.renderpearl.backend.opengl.VertexArray$Separate")
public abstract class VertexArraySeparateMixin {
    @Unique private GpuBuffer[] lads$speed$gpua$attached;
    @Unique private long[] lads$speed$gpua$offsets;

    @WrapOperation(method = "bind", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/ARBVertexAttribBinding;glBindVertexBuffer(IIJI)V"))
    private void lads$speed$gpua$attachOnce(int slot, int handle, long offset, int stride, Operation<Void> original,
            @Local(argsOnly = true) GpuBufferSlice[] vertexBuffers) {
        if (slot < 0 || slot >= vertexBuffers.length) {
            original.call(slot, handle, offset, stride);
            return;
        }
        if (lads$speed$gpua$attached == null || lads$speed$gpua$attached.length < vertexBuffers.length) {
            lads$speed$gpua$attached = new GpuBuffer[vertexBuffers.length]; // nothing known about any slot
            lads$speed$gpua$offsets = new long[vertexBuffers.length];
        }
        // 0: the game detaches first on some Mesa drivers, and the attach that follows must then happen
        GpuBuffer buffer = handle == 0 ? null : vertexBuffers[slot].buffer();
        if (buffer != null && lads$speed$gpua$attached[slot] == buffer && lads$speed$gpua$offsets[slot] == offset
                && SpeedFeature.GL_LEAN.on()) return;
        original.call(slot, handle, offset, stride);
        lads$speed$gpua$attached[slot] = buffer;
        lads$speed$gpua$offsets[slot] = offset;
    }
}
