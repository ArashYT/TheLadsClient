package com.thelads.core.v26_2.speed.chunks.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.perf.speed.chunks.WrapFactor;
import com.thelads.core.v26_2.speed.SpeedMixin;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Every chunk lookup on the client wraps x and z around the grid width, which is fixed for the life of the grid. */
@SpeedMixin(feature = "chunks.clientIndex", rivals = {"moonrise", "c2me"})
@Mixin(targets = "net.minecraft.client.multiplayer.ClientChunkCache$Storage")
public abstract class ClientChunkSlotMixin {
    @Shadow @Final private int viewRange;
    /** 0 until the grid is built, and for a width without one: vanilla divides then. */
    @Unique private long lads$speed$chunks$wrap;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void lads$speed$chunks$prepare(CallbackInfo ci) {
        this.lads$speed$chunks$wrap = WrapFactor.of(this.viewRange);
    }

    @WrapOperation(method = "getIndex(II)I", at = @At(value = "INVOKE", target = "Ljava/lang/Math;floorMod(II)I"))
    private int lads$speed$chunks$wrapAround(int chunk, int width, Operation<Integer> original) {
        long factor = this.lads$speed$chunks$wrap;
        if (factor == 0L || width != this.viewRange || !SpeedFeature.CHUNKS_CLIENT_INDEX.on()) return original.call(chunk, width);
        return WrapFactor.floorMod(chunk, width, factor);
    }
}
