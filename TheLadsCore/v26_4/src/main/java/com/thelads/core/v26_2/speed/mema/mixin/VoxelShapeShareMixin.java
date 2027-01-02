package com.thelads.core.v26_2.speed.mema.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.mema.SharedShapes;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.DiscreteVoxelShape;
import net.minecraft.world.phys.shapes.SliceShape;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** One grid for equal shapes, and one slice for equal sides; vanilla still decides what a side becomes. */
@SpeedMixin(feature = "mem.shapes", rivals = {"ferritecore"})
@Mixin(VoxelShape.class)
abstract class VoxelShapeShareMixin {
    @Shadow @Final protected DiscreteVoxelShape shape;

    @ModifyVariable(method = "<init>(Lnet/minecraft/world/phys/shapes/DiscreteVoxelShape;)V", at = @At("HEAD"), ordinal = 0, argsOnly = true)
    private static DiscreteVoxelShape lads$speed$mema$grid(DiscreteVoxelShape grid) {
        return SharedShapes.grid(grid);
    }

    @WrapOperation(method = "calculateFace(Lnet/minecraft/core/Direction;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
        at = @At(value = "NEW", target = "(Lnet/minecraft/world/phys/shapes/VoxelShape;Lnet/minecraft/core/Direction$Axis;I)Lnet/minecraft/world/phys/shapes/SliceShape;"))
    private SliceShape lads$speed$mema$slice(VoxelShape of, Direction.Axis axis, int layer, Operation<SliceShape> original) {
        return SharedShapes.slice(original.call(of, axis, layer), of, shape, axis, layer);
    }
}
