package com.thelads.core.v1_21_1.packcompat.mixin;

import com.thelads.core.v1_21_1.packcompat.HomestyleShapeCache;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

// Homestyle builds each furniture outline by joining its boxes one at a time. The boxes are collected
// instead and the finished outline comes from HomestyleShapeCache; a cache miss joins them as before.
// The cache only takes over for the Homestyle build it was written against, otherwise both calls pass through.
@Pseudo
@Mixin(targets = "com.homestyle.block.StudioFurniture", remap = false)
public abstract class HomestyleStudioFurnitureMixin {
    @Redirect(method = "load", remap = false, require = 0, at = @At(value = "INVOKE", remap = false,
        target = "Lnet/minecraft/class_259;method_1082(Lnet/minecraft/class_265;Lnet/minecraft/class_265;Lnet/minecraft/class_247;)Lnet/minecraft/class_265;"))
    private static VoxelShape lads$collectBox(VoxelShape shape, VoxelShape box, BooleanOp op) {
        return HomestyleShapeCache.foldAdd(shape, box, op);
    }

    @Redirect(method = "load", remap = false, require = 0, at = @At(value = "INVOKE", remap = false,
        target = "Lnet/minecraft/class_265;method_1097()Lnet/minecraft/class_265;"))
    private static VoxelShape lads$cachedOutline(VoxelShape shape) {
        return HomestyleShapeCache.foldEnd(shape);
    }
}
