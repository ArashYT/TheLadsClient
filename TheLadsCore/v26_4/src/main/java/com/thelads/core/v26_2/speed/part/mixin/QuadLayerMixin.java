package com.thelads.core.v26_2.speed.part.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.thelads.core.client.ParticleCore;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.part.QuadBlock;
import java.util.Map;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** See {@link QuadBlock}. Goes before Particle Core's vertex code (QuadParticleRenderStateMixin), which then has nothing to do. */
@SpeedMixin(feature = "render.particleFast", rivals = {"sodium", "embeddium", "iris", "vulkanmod", "particle_core", "asyncparticles"})
@Mixin(QuadParticleRenderState.class)
public abstract class QuadLayerMixin {
    @Shadow @Final private Map<SingleQuadParticle.Layer, ?> particles;

    @WrapMethod(method = "buildLayer")
    private void lads$speed$part$writeLayer(SingleQuadParticle.Layer layer, VertexConsumer builder, Operation<Void> original) {
        if (SpeedFeature.RENDER_PARTICLE_FAST.on() && ((Object) this).getClass() == QuadParticleRenderState.class) {
            Object storage = null;
            boolean ours = false;
            try {
                storage = this.particles.get(layer);
                ours = QuadBlock.fits(storage, builder)
                        && (!QuadBlock.CHECK.next() || QuadBlock.proves(storage, scratch -> original.call(layer, scratch)));
            } catch (Throwable t) {
                SpeedFeature.fail(SpeedFeature.RENDER_PARTICLE_FAST, t);
            }
            if (ours) {
                ParticleCore.timeBegin();
                try {
                    QuadBlock.write(storage, builder);
                } catch (Throwable t) {
                    // room is taken in the buffer by now: the game must not write this layer a second time
                    SpeedFeature.fail(SpeedFeature.RENDER_PARTICLE_FAST, t);
                } finally {
                    ParticleCore.timeEnd();
                }
                return;
            }
        }
        original.call(layer, builder);
    }
}
