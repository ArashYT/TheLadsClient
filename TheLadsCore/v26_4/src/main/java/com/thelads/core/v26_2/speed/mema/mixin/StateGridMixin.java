package com.thelads.core.v26_2.speed.mema.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.mema.StateGrid;
import java.util.Map;
import java.util.function.BiConsumer;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.Property;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** One {@link StateGrid} for a block instead of a neighbour table for each state; otherwise vanilla fills its tables. */
@SpeedMixin(feature = "mem.states", rivals = {"ferritecore"})
@Mixin(StateDefinition.class)
abstract class StateGridMixin {
    @WrapOperation(method = "createMultiPropertyStates(Ljava/lang/Object;Lnet/minecraft/world/level/block/state/StateDefinition$Factory;Ljava/util/Map;)Lcom/google/common/collect/ImmutableList;",
        at = @At(value = "INVOKE", target = "Ljava/util/Map;forEach(Ljava/util/function/BiConsumer;)V"))
    private static void lads$speed$mema$tables(Map<?, ?> byValues, BiConsumer<?, ?> fill, Operation<Void> original,
            @Local(argsOnly = true) Map<String, Property<?>> properties) {
        if (!StateGrid.place(properties, byValues)) original.call(byValues, fill);
    }
}
