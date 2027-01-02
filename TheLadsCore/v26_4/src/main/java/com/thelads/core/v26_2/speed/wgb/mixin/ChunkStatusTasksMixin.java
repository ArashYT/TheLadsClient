package com.thelads.core.v26_2.speed.wgb.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.wgb.FeatureGate;
import java.util.concurrent.CompletableFuture;
import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatusTasks;
import net.minecraft.world.level.chunk.status.ChunkStep;
import net.minecraft.world.level.chunk.status.WorldGenContext;
import org.spongepowered.asm.mixin.Mixin;

/** Sends the steps that touch neighbour chunks through {@link FeatureGate}. */
@SpeedMixin(feature = "worldgen.parallelFeatures", rivals = {"c2me", "noisium", "noisiumed", "moonrise", "vmp", "lithium"})
@Mixin(ChunkStatusTasks.class)
public abstract class ChunkStatusTasksMixin {
    @WrapMethod(method = "generateFeatures")
    private static CompletableFuture<ChunkAccess> lads$speed$wgb$features(
            WorldGenContext context, ChunkStep step, StaticCache2D<GenerationChunkHolder> chunks, ChunkAccess chunk,
            Operation<CompletableFuture<ChunkAccess>> original) {
        return FeatureGate.features(context.level(), chunk, () -> original.call(context, step, chunks, chunk));
    }

    @WrapMethod(method = "initializeLight")
    private static CompletableFuture<ChunkAccess> lads$speed$wgb$light(
            WorldGenContext context, ChunkStep step, StaticCache2D<GenerationChunkHolder> chunks, ChunkAccess chunk,
            Operation<CompletableFuture<ChunkAccess>> original) {
        return FeatureGate.light(context.level(), chunk, () -> original.call(context, step, chunks, chunk));
    }

    @WrapMethod(method = "generateSpawn")
    private static CompletableFuture<ChunkAccess> lads$speed$wgb$animals(
            WorldGenContext context, ChunkStep step, StaticCache2D<GenerationChunkHolder> chunks, ChunkAccess chunk,
            Operation<CompletableFuture<ChunkAccess>> original) {
        return FeatureGate.animals(context.level(), chunk, () -> original.call(context, step, chunks, chunk));
    }
}
