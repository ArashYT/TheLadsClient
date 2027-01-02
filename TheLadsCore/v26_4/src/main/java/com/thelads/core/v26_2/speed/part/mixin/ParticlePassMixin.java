package com.thelads.core.v26_2.speed.part.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.part.LightPass;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.state.level.ParticlesRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Opens and closes the {@link LightPass} round the collecting of a frame's particles. */
@SpeedMixin(feature = "particles.light", rivals = {"particle_core", "asyncparticles"})
@Mixin(ParticleEngine.class)
public abstract class ParticlePassMixin {
    @Shadow protected ClientLevel level;

    @WrapMethod(method = "extract")
    private void lads$speed$part$lightPass(ParticlesRenderState state, Frustum frustum, Camera camera, float partialTick, Operation<Void> original) {
        boolean opened = LightPass.open(this.level);
        try {
            original.call(state, frustum, camera, partialTick);
        } finally {
            if (opened) LightPass.close();
        }
    }
}
