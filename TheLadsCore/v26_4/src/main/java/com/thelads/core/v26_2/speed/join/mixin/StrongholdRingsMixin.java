package com.thelads.core.v26_2.speed.join.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.join.RingPool;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Sends the ring searches to {@link RingPool} and lets whoever waits for them help. */
@SpeedMixin(feature = "join.strongholdRings", rivals = {"c2me"})
@Mixin(ChunkGeneratorStructureState.class)
abstract class StrongholdRingsMixin {
    @ModifyArg(method = "generateRingPositions", index = 1, at = @At(value = "INVOKE",
            target = "Ljava/util/concurrent/CompletableFuture;supplyAsync(Ljava/util/function/Supplier;Ljava/util/concurrent/Executor;)Ljava/util/concurrent/CompletableFuture;"))
    private Executor lads$speed$join$ringPool(Executor vanilla) {
        return SpeedFeature.JOIN_STRONGHOLD_RINGS.on() ? RingPool.INSTANCE : vanilla;
    }

    @WrapOperation(method = "getRingPositionsFor", at = @At(value = "INVOKE", target = "Ljava/util/concurrent/CompletableFuture;join()Ljava/lang/Object;"))
    private Object lads$speed$join$helpRings(CompletableFuture<?> places, Operation<Object> original) {
        if (!places.isDone() && SpeedFeature.JOIN_STRONGHOLD_RINGS.on()) RingPool.INSTANCE.help(places);
        return original.call(places);
    }
}
