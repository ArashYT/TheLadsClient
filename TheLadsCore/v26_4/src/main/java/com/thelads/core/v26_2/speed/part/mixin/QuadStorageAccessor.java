package com.thelads.core.v26_2.speed.part.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** One layer's particles: twelve floats (place, rotation, size, texture corners) and two ints (color, light) each. */
@SpeedMixin(feature = "render.particleFast", rivals = {"sodium", "embeddium", "iris", "vulkanmod", "particle_core", "asyncparticles"})
@Mixin(targets = "net.minecraft.client.renderer.state.level.QuadParticleRenderState$Storage")
public interface QuadStorageAccessor {
    @Accessor("floatValues") float[] lads$speed$part$floats();

    @Accessor("intValues") int[] lads$speed$part$ints();

    @Accessor("currentParticleIndex") int lads$speed$part$count();
}
