package com.thelads.core.v26_2.speed.boot.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.boot.GridUnion;
import net.minecraft.world.phys.shapes.BitSetDiscreteVoxelShape;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.DiscreteVoxelShape;
import net.minecraft.world.phys.shapes.IndexMerger;
import org.spongepowered.asm.mixin.Mixin;

/** Method by vancevoj (Antimatter), rebuilt for Lads. See {@link GridUnion}; the first unions are compared with the game's. */
@SpeedMixin(feature = "boot.gridUnion")
@Mixin(BitSetDiscreteVoxelShape.class)
abstract class BitGridUnionMixin {
    @WrapMethod(method = "join")
    private static BitSetDiscreteVoxelShape lads$speed$boot$byRows(DiscreteVoxelShape first, DiscreteVoxelShape second,
            IndexMerger x, IndexMerger y, IndexMerger z, BooleanOp op, Operation<BitSetDiscreteVoxelShape> own) {
        if (op != BooleanOp.OR || !SpeedFeature.BOOT_GRID_UNION.on()) return own.call(first, second, x, y, z, op);
        BitSetDiscreteVoxelShape union = GridUnion.join(first, second, x, y, z);
        if (union == null) return own.call(first, second, x, y, z, op);
        if (GridUnion.check()) {
            BitSetDiscreteVoxelShape vanilla = own.call(first, second, x, y, z, op);
            if (!GridUnion.same(union, vanilla)) SpeedFeature.fail(SpeedFeature.BOOT_GRID_UNION, new IllegalStateException("union differs from the game's"));
            return vanilla;
        }
        return union;
    }
}
