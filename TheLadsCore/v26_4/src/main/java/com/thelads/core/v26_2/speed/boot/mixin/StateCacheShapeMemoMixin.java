package com.thelads.core.v26_2.speed.boot.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.boot.ShapeMemo;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;

/** Marks the time in which {@link ShapeMemo} may answer. */
@SpeedMixin(feature = "boot.shapeMemo")
@Mixin(BlockBehaviour.BlockStateBase.class)
abstract class StateCacheShapeMemoMixin {
    @WrapMethod(method = "initCache")
    private void lads$speed$boot$withMemo(Operation<Void> own) {
        ShapeMemo.enter();
        try {
            own.call();
        } finally {
            ShapeMemo.leave();
        }
    }
}
