package com.thelads.core.v26_2.speed.mema.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.mema.SharedStates;
import net.minecraft.world.level.block.state.StateHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** One value array for equal states of different blocks. */
@SpeedMixin(feature = "mem.states", rivals = {"ferritecore"})
@Mixin(StateHolder.class)
abstract class StateValuesMixin {
    @ModifyVariable(method = "<init>(Ljava/lang/Object;[Lnet/minecraft/world/level/block/state/properties/Property;[Ljava/lang/Comparable;)V",
        at = @At("HEAD"), ordinal = 0, argsOnly = true)
    private static Comparable<?>[] lads$speed$mema$values(Comparable<?>[] values) {
        return SharedStates.values(values);
    }
}
