package com.thelads.core.v26_2.speed.sima.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.sima.RecentChunks;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Asks the chunk source for a recent chunk first; see {@link ServerChunkCacheAccessMixin}. */
@SpeedMixin(feature = "sim.chunkAccess", rivals = {"lithium", "c2me", "moonrise", "vmp", "servercore"})
@Mixin(Level.class)
public class LevelRecentChunkMixin {
    @WrapOperation(method = "getChunk(II)Lnet/minecraft/world/level/chunk/LevelChunk;", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;)Lnet/minecraft/world/level/chunk/ChunkAccess;"))
    private ChunkAccess lads$speed$sima$recentFirst(Level level, int x, int z, ChunkStatus status,
            Operation<ChunkAccess> original) {
        if (SpeedFeature.SIM_CHUNK_ACCESS.on() && level.getChunkSource() instanceof RecentChunks recent) {
            LevelChunk chunk = recent.lads$speed$sima$recent(x, z);
            if (chunk != null) {
                return chunk;
            }
        }
        return original.call(level, x, z, status);
    }
}
