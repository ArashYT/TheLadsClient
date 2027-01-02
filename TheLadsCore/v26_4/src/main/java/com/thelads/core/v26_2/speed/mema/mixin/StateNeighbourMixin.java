package com.thelads.core.v26_2.speed.mema.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.mema.StateGrid;
import net.minecraft.world.level.block.state.StateHolder;
import net.minecraft.world.level.block.state.properties.Property;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A state placed in a {@link StateGrid} finds its neighbours there, after vanilla has checked the value. */
@SpeedMixin(feature = "mem.states", rivals = {"ferritecore"})
@Mixin(StateHolder.class)
abstract class StateNeighbourMixin implements StateGrid.GridState {
    @Unique private StateGrid lads$speed$mema$grid;
    @Unique private int lads$speed$mema$index;

    @Override
    public void lads$speed$mema$grid(StateGrid grid, int index) {
        lads$speed$mema$grid = grid;
        lads$speed$mema$index = index;
    }

    @Inject(method = "setValueInternal(Lnet/minecraft/world/level/block/state/properties/Property;ILjava/lang/Comparable;)Ljava/lang/Object;",
        at = @At(value = "FIELD", target = "Lnet/minecraft/world/level/block/state/StateHolder;neighbors:[[Ljava/lang/Object;", opcode = Opcodes.GETFIELD),
        cancellable = true)
    private void lads$speed$mema$neighbour(Property<?> property, int propertyIndex, Comparable<?> value, CallbackInfoReturnable<Object> cir,
            @Local(ordinal = 1) int valueIndex) {
        StateGrid grid = lads$speed$mema$grid;
        if (grid != null) cir.setReturnValue(grid.neighbour(lads$speed$mema$index, propertyIndex, valueIndex));
    }
}
