package com.thelads.core.v26_2.speed.boot.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.boot.IdentityAnswers;
import com.thelads.core.v26_2.speed.boot.ShapeMemo;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;

/** Method by vancevoj (Antimatter), rebuilt for Lads. See {@link ShapeMemo}; after loading this only passes through. */
@SpeedMixin(feature = "boot.shapeMemo")
@Mixin(Shapes.class)
abstract class ShapesMemoMixin {
    @WrapMethod(method = "joinIsNotEmpty(Lnet/minecraft/world/phys/shapes/VoxelShape;Lnet/minecraft/world/phys/shapes/VoxelShape;Lnet/minecraft/world/phys/shapes/BooleanOp;)Z")
    private static boolean lads$speed$boot$remember(VoxelShape first, VoxelShape second, BooleanOp op, Operation<Boolean> own) {
        IdentityAnswers table = ShapeMemo.open() ? ShapeMemo.active() : null;
        if (table == null) return own.call(first, second, op);
        Boolean kept = table.get(first, second, op);
        if (kept != null && !ShapeMemo.check()) return kept;
        boolean answer = own.call(first, second, op);
        if (kept == null) table.put(first, second, op, answer);
        else if (kept != answer) SpeedFeature.fail(SpeedFeature.BOOT_SHAPE_MEMO, new IllegalStateException("kept answer differs from the game's"));
        return answer;
    }
}
