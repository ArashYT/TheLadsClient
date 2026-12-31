package com.thelads.core.v1_21_1.packcompat.mixin;

import it.unimi.dsi.fastutil.doubles.DoubleList;
import net.minecraft.world.phys.shapes.ArrayVoxelShape;
import net.minecraft.world.phys.shapes.DiscreteVoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ArrayVoxelShape.class)
public interface ArrayVoxelShapeInvoker {
    @Invoker("<init>")
    static ArrayVoxelShape lads$create(DiscreteVoxelShape shape, DoubleList xs, DoubleList ys, DoubleList zs) {
        throw new AssertionError();
    }
}
