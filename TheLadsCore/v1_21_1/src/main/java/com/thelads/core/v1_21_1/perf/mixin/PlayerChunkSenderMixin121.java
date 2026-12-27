package com.thelads.core.v1_21_1.perf.mixin;

import com.thelads.core.v1_21_1.feature.ChunkPriority121;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.PlayerChunkSender;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Smart Chunk Priority for 1.21.1: biases the sort key of the chunk batch sent by the integrated server
 * toward the player's look direction. Only runs on the integrated server; remote servers are untouched.
 */
@Mixin(PlayerChunkSender.class)
public abstract class PlayerChunkSenderMixin121 {
    @Inject(method = "sendNextChunks", at = @At("HEAD"), require = 1)
    private void lads$begin(ServerPlayer player, CallbackInfo ci) {
        ChunkPriority121.begin(player);
    }

    @Inject(method = "sendNextChunks", at = @At("RETURN"), require = 1)
    private void lads$end(ServerPlayer player, CallbackInfo ci) {
        ChunkPriority121.end();
    }

    @Inject(method = "method_52389", at = @At("HEAD"), cancellable = true, require = 1)
    private static void lads$key(ChunkPos center, LevelChunk chunk, CallbackInfoReturnable<Integer> cir) {
        if (!ChunkPriority121.active()) return;
        ChunkPos pos = chunk.getPos();
        cir.setReturnValue(ChunkPriority121.key(pos.x - center.x, pos.z - center.z));
    }
}
