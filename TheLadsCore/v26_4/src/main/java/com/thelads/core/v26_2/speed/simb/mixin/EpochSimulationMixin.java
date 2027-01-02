package com.thelads.core.v26_2.speed.simb.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.simb.TickEpoch;
import net.minecraft.server.level.SimulationChunkTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The only place the simulation levels change; see {@link TickEpoch}. */
@SpeedMixin(feature = "sim.beDispatch", rivals = {"lithium", "c2me", "moonrise", "servercore", "vmp"})
@Mixin(SimulationChunkTracker.class)
public abstract class EpochSimulationMixin {
    @Inject(method = "setLevel(JI)V", at = @At("RETURN"))
    private void lads$speed$simb$levelChanged(long node, int level, CallbackInfo ci) {
        TickEpoch.bump();
    }
}
