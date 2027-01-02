package com.thelads.core.v26_2.speed.part.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.part.LightPass;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndLightGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * See {@link LightPass}. Particle Core's own reuse (ParticleLightNoBoxMixin) answers at the head of the method, so this
 * only sees the particles it has no answer for.
 */
@SpeedMixin(feature = "particles.light", rivals = {"particle_core", "asyncparticles"})
@Mixin(Particle.class)
public abstract class ParticleLightShareMixin {
    @WrapOperation(method = "getLightCoords(F)I", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/util/LightCoordsUtil;getLightCoords(Lnet/minecraft/world/level/BlockAndLightGetter;Lnet/minecraft/core/BlockPos;)I"))
    private int lads$speed$part$shareLight(BlockAndLightGetter level, BlockPos pos, Operation<Integer> original) {
        boolean covered = false, known = false;
        int light = 0;
        try {
            covered = LightPass.covers(level, pos);
            if (covered && LightPass.known(pos)) {
                light = LightPass.light();
                known = true;
            }
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.PARTICLES_LIGHT, t);
            covered = known = false;
        }
        if (known && !LightPass.CHECK.next()) return light;
        int vanilla = original.call(level, pos);
        if (known) {
            if (vanilla != light) {
                SpeedFeature.fail(SpeedFeature.PARTICLES_LIGHT, new IllegalStateException("light differs at " + pos + ": " + light + " / " + vanilla));
            }
        } else if (covered) {
            try {
                LightPass.keep(pos, vanilla);
            } catch (Throwable t) {
                SpeedFeature.fail(SpeedFeature.PARTICLES_LIGHT, t);
            }
        }
        return vanilla;
    }
}
