package com.thelads.core.v26_2.speed.simb.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.simb.TickEpoch;
import net.minecraft.server.level.ChunkHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A chunk's full status follows its ticket level; see {@link TickEpoch}. */
@SpeedMixin(feature = "sim.beDispatch", rivals = {"lithium", "c2me", "moonrise", "servercore", "vmp"})
@Mixin(ChunkHolder.class)
public abstract class EpochChunkHolderMixin {
    @Inject(method = "setTicketLevel(I)V", at = @At("RETURN"))
    private void lads$speed$simb$levelChanged(int level, CallbackInfo ci) {
        TickEpoch.bump();
    }
}
