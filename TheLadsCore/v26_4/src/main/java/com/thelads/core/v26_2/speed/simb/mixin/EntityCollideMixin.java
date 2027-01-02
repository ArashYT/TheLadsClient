package com.thelads.core.v26_2.speed.simb.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.simb.BlockSweep;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * See {@link BlockSweep}. Also used for the own player, whose position goes to the server, so the result has to be the
 * game's to the last bit; the first calls and a few later ones are compared that way.
 */
@SpeedMixin(feature = "sim.collide", rivals = {"lithium", "moonrise"})
@Mixin(Entity.class)
public abstract class EntityCollideMixin {
    @Shadow
    private static Vec3 collideWithShapes(Vec3 movement, AABB boundingBox, List<VoxelShape> shapes) {
        throw new AssertionError();
    }

    @Unique private static final BlockSweep.ShapeStop lads$speed$simb$shapeStop =
            (movement, box, shapes) -> collideWithShapes(movement, box, shapes);

    @WrapMethod(method = "collideBoundingBox(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Lnet/minecraft/world/level/Level;Ljava/util/List;)Lnet/minecraft/world/phys/Vec3;")
    private static Vec3 lads$speed$simb$sweep(Entity source, Vec3 movement, AABB box, Level level, List<VoxelShape> entityColliders,
            Operation<Vec3> original) {
        if (!SpeedFeature.SIM_COLLIDE.on() || !entityColliders.isEmpty()) return original.call(source, movement, box, level, entityColliders);
        Vec3 left;
        try {
            left = BlockSweep.collide(source, movement, box, level, lads$speed$simb$shapeStop);
            if (left != null && BlockSweep.CHECK.next()) {
                Vec3 vanilla = original.call(source, movement, box, level, entityColliders);
                if (!BlockSweep.same(left, vanilla)) {
                    // Another thread may have changed a block in between: look once more before giving up.
                    left = BlockSweep.collide(source, movement, box, level, lads$speed$simb$shapeStop);
                    vanilla = original.call(source, movement, box, level, entityColliders);
                    if (left != null && !BlockSweep.same(left, vanilla)) {
                        SpeedFeature.fail(SpeedFeature.SIM_COLLIDE, new IllegalStateException("collision differs: " + left + " / " + vanilla + " for " + movement + " of " + box));
                    }
                }
                return vanilla;
            }
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.SIM_COLLIDE, t);
            left = null;
        }
        return left != null ? left : original.call(source, movement, box, level, entityColliders);
    }
}
