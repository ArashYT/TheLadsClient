package com.thelads.core.v26_2.speed.gpua.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.perf.speed.simb.Sample;
import com.thelads.core.v26_2.speed.SpeedMixin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Asking OpenGL for errors makes the game wait for the driver, and the game asks before and after every texture copy. Here the
 * first copies and one in 256 are still checked. Creating textures and buffers, and reading back to memory, keep every check.
 */
@SpeedMixin(feature = "gl.lean")
@Mixin(targets = "com.mojang.renderpearl.backend.opengl.GlCommandEncoder")
public abstract class GlCommandEncoderMixin {
    @Unique private final Sample lads$speed$gpua$check = new Sample(64, 256);
    /** The question after the copy was seen: without it, skipping the one before would blame a copy for an older error. */
    @Unique private boolean lads$speed$gpua$paired;
    @Unique private boolean lads$speed$gpua$unchecked;

    @WrapOperation(
            method = {"writeToTexture", "copyBufferToTexture", "copyTextureToTexture"},
            at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/backend/opengl/GlStateManager;clearGlErrors()V"))
    private void lads$speed$gpua$before(Operation<Void> original) {
        lads$speed$gpua$unchecked = SpeedFeature.GL_LEAN.on() && lads$speed$gpua$paired && !lads$speed$gpua$check.next();
        if (!lads$speed$gpua$unchecked) original.call();
    }

    @WrapOperation(
            method = {"writeToTexture", "copyBufferToTexture", "copyTextureToTexture"},
            at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL33C;glGetError()I"))
    private int lads$speed$gpua$after(Operation<Integer> original) {
        lads$speed$gpua$paired = true;
        return lads$speed$gpua$unchecked ? 0 : original.call();
    }
}
