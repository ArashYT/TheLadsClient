package com.thelads.core.v1_21_1.packcompat.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thelads.core.v1_21_1.packcompat.HomestyleShapeCache;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

// Homestyle turns every furniture outline to three more facings at start by joining its boxes again.
// The turned outline is read from HomestyleShapeCache when it was built on an earlier start.
@Pseudo
@Mixin(targets = "com.homestyle.block.ShapeUtil", remap = false)
public abstract class HomestyleShapeUtilMixin {
    @WrapMethod(method = "rotate", remap = false, require = 0)
    private static VoxelShape lads$cachedRotate(VoxelShape shape, Direction facing, Operation<VoxelShape> original) {
        return HomestyleShapeCache.rotate(shape, facing, () -> original.call(shape, facing));
    }
}
