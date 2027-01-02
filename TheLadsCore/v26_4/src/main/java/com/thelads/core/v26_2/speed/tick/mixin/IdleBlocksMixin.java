package com.thelads.core.v26_2.speed.tick.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.tick.IdleBlocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Leaves out the tick of a client block entity that is at rest. Lithium puts those to sleep itself. */
@SpeedMixin(feature = "tick.idleBlocks", rivals = {"lithium"})
@Mixin(targets = "net.minecraft.world.level.chunk.LevelChunk$BoundTickingBlockEntity")
public abstract class IdleBlocksMixin {
    @Shadow @Final private BlockEntity blockEntity;

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void lads$speed$tick$rest(CallbackInfo ci) {
        if (IdleBlocks.resting(this, blockEntity)) ci.cancel();
    }
}
