package com.thelads.core.v26_2.mcopt.frame.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.thelads.core.client.ParticleCore;
import net.minecraft.client.particle.QuadParticleGroup;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** QuadParticleGroupMixin without the boxing: only the frustum test's result is touched, so the call stays vanilla and still chains. */
@Mixin(QuadParticleGroup.class)
public abstract class QuadParticleGroupNoBoxMixin {
    @ModifyExpressionValue(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/culling/Frustum;pointInFrustum(DDD)Z"))
    private boolean ladsCullResult(boolean inFrustum) {
        // Off: draw everything, but only while we are the ones deciding (active); otherwise this is vanilla's own test.
        boolean visible = inFrustum || ParticleCore.active() && !ParticleCore.culling();
        if (visible) ParticleCore.drawn++; else ParticleCore.culled++;
        return visible;
    }
}
