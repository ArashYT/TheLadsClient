package com.thelads.core.v26_2.speed.part.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.part.ParticleSweep;
import java.util.List;
import net.minecraft.client.particle.Particle;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** See {@link ParticleSweep}. The first movements and a few later ones are compared with the game's to the last bit. */
@SpeedMixin(feature = "particles.collide", rivals = {"lithium", "moonrise", "asyncparticles"})
@Mixin(Particle.class)
public abstract class ParticleCollideMixin {
    @WrapOperation(method = "move(DDD)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;collideBoundingBox(Lnet/minecraft/world/phys/shapes/CollisionContext;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Lnet/minecraft/world/level/Level;Ljava/util/List;)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 lads$speed$part$sweep(CollisionContext context, Vec3 movement, AABB box, Level level, List<VoxelShape> others,
            Operation<Vec3> original) {
        if (!SpeedFeature.PARTICLES_COLLIDE.on() || !others.isEmpty()) return original.call(context, movement, box, level, others);
        Vec3 left;
        try {
            left = ParticleSweep.collide(context, movement, box, level);
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.PARTICLES_COLLIDE, t);
            left = null;
        }
        if (left != null && !ParticleSweep.CHECK.next()) return left;
        Vec3 vanilla = original.call(context, movement, box, level, others);
        if (left != null && !ParticleSweep.same(left, vanilla)) {
            SpeedFeature.fail(SpeedFeature.PARTICLES_COLLIDE,
                    new IllegalStateException("collision differs: " + left + " / " + vanilla + " for " + movement + " of " + box));
        }
        return vanilla;
    }
}
