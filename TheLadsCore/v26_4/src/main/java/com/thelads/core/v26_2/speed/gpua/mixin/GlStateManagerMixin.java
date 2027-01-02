package com.thelads.core.v26_2.speed.gpua.mixin;

import com.mojang.renderpearl.backend.opengl.GlStateManager;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import org.lwjgl.opengl.GL33C;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** When the game would bind a framebuffer for reading and then for drawing, one call does both. Uses the game's own record. */
@SpeedMixin(feature = "gl.lean")
@Mixin(GlStateManager.class)
public abstract class GlStateManagerMixin {
    @Shadow private int readFbo;
    @Shadow private int writeFbo;

    @Inject(method = "_glBindFramebuffer(II)V", at = @At("HEAD"), cancellable = true)
    private void lads$speed$gpua$bindBoth(int target, int framebuffer, CallbackInfo ci) {
        if (target != GL33C.GL_FRAMEBUFFER || readFbo == framebuffer || writeFbo == framebuffer || !SpeedFeature.GL_LEAN.on()) return;
        GL33C.glBindFramebuffer(GL33C.GL_FRAMEBUFFER, framebuffer);
        readFbo = framebuffer;
        writeFbo = framebuffer;
        ci.cancel();
    }
}
