package com.thelads.core.v26_2.speed.simb.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.simb.TickEpoch;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The three places the "entities are loaded" state changes; see {@link TickEpoch}. */
@SpeedMixin(feature = "sim.beDispatch", rivals = {"lithium", "c2me", "moonrise", "servercore", "vmp"})
@Mixin(PersistentEntitySectionManager.class)
public abstract class EpochEntityLoadMixin {
    @Inject(method = {"requestChunkLoad(J)V", "processPendingLoads()V"}, at = @At("RETURN"))
    private void lads$speed$simb$loadChanged(CallbackInfo ci) {
        TickEpoch.bump();
    }

    @Inject(method = "processChunkUnload(J)Z", at = @At("RETURN"))
    private void lads$speed$simb$unloadChanged(CallbackInfoReturnable<Boolean> cir) {
        TickEpoch.bump();
    }
}
