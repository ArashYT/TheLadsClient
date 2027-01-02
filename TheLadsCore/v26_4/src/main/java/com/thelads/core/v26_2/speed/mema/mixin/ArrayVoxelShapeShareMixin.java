package com.thelads.core.v26_2.speed.mema.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.mema.SharedShapes;
import it.unimi.dsi.fastutil.doubles.DoubleList;
import net.minecraft.world.phys.shapes.ArrayVoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** One list for equal coordinates. The array constructor ends up in this one too. */
@SpeedMixin(feature = "mem.shapes", rivals = {"ferritecore"})
@Mixin(ArrayVoxelShape.class)
abstract class ArrayVoxelShapeShareMixin {
    @Unique private static final String lads$speed$mema$INIT = "<init>(Lnet/minecraft/world/phys/shapes/DiscreteVoxelShape;"
        + "Lit/unimi/dsi/fastutil/doubles/DoubleList;Lit/unimi/dsi/fastutil/doubles/DoubleList;Lit/unimi/dsi/fastutil/doubles/DoubleList;)V";

    @ModifyVariable(method = lads$speed$mema$INIT, at = @At("HEAD"), ordinal = 0, argsOnly = true)
    private static DoubleList lads$speed$mema$xs(DoubleList xs) {
        return SharedShapes.coords(xs);
    }

    @ModifyVariable(method = lads$speed$mema$INIT, at = @At("HEAD"), ordinal = 1, argsOnly = true)
    private static DoubleList lads$speed$mema$ys(DoubleList ys) {
        return SharedShapes.coords(ys);
    }

    @ModifyVariable(method = lads$speed$mema$INIT, at = @At("HEAD"), ordinal = 2, argsOnly = true)
    private static DoubleList lads$speed$mema$zs(DoubleList zs) {
        return SharedShapes.coords(zs);
    }
}
