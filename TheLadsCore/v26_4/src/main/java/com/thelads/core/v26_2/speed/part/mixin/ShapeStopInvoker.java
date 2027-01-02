package com.thelads.core.v26_2.speed.part.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** The game's own stop rule, for blocks that are not full cubes. */
@SpeedMixin(feature = "particles.collide", rivals = {"lithium", "moonrise", "asyncparticles"})
@Mixin(Entity.class)
public interface ShapeStopInvoker {
    @Invoker("collideWithShapes")
    static Vec3 lads$speed$part$collideWithShapes(Vec3 movement, AABB boundingBox, List<VoxelShape> shapes) {
        throw new AssertionError();
    }
}
