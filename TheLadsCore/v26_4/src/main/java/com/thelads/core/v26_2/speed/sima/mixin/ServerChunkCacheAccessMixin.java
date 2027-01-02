package com.thelads.core.v26_2.speed.sima.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.sima.RecentChunks;
import com.thelads.core.v26_2.speed.sima.TicketMemo;
import com.thelads.core.v26_2.speed.sima.TicketRemovals;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.Ticket;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.TicketStorage;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Two shortcuts for chunks the server already has. A chunk among the game's own four most recent ones is handed out
 * from that list directly. And asking for a loaded chunk adds a one tick load ticket every time; the second identical
 * one before tickets age only resets a countdown that was not running yet, so it is skipped.
 */
@SpeedMixin(feature = "sim.chunkAccess", rivals = {"lithium", "c2me", "moonrise", "vmp", "servercore"})
@Mixin(ServerChunkCache.class)
public class ServerChunkCacheAccessMixin implements RecentChunks {
    @Shadow
    @Final
    private Thread mainThread;

    @Shadow
    @Final
    private TicketStorage ticketStorage;

    @Shadow
    @Final
    private long[] lastChunkPos;

    @Shadow
    @Final
    private ChunkStatus[] lastChunkStatus;

    @Shadow
    @Final
    private ChunkAccess[] lastChunk;

    @Unique
    private final TicketMemo lads$speed$sima$tickets = new TicketMemo();

    @Override
    public LevelChunk lads$speed$sima$recent(int x, int z) {
        if (Thread.currentThread() != this.mainThread) {
            return null;
        }
        long pos = ChunkPos.pack(x, z);
        for (int i = 0; i < this.lastChunkPos.length; i++) {
            if (this.lastChunkPos[i] == pos && this.lastChunkStatus[i] == ChunkStatus.FULL) {
                // An entry without a chunk (or a wrapped one) is the game's to sort out.
                return this.lastChunk[i] instanceof LevelChunk chunk ? chunk : null;
            }
        }
        return null;
    }

    @WrapOperation(method = "getChunkFutureMainThread", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerChunkCache;addTicket(Lnet/minecraft/server/level/Ticket;Lnet/minecraft/world/level/ChunkPos;)V"))
    private void lads$speed$sima$ticketOnce(ServerChunkCache self, Ticket ticket, ChunkPos pos, Operation<Void> original) {
        if (!SpeedFeature.SIM_CHUNK_ACCESS.on() || Thread.currentThread() != this.mainThread
                || !(this.ticketStorage instanceof TicketRemovals storage)) {
            original.call(self, ticket, pos);
            return;
        }
        long key = pos.pack();
        long removals = storage.lads$speed$sima$removals();
        if (this.lads$speed$sima$tickets.has(key, ticket.getTicketLevel(), removals)) {
            return;
        }
        original.call(self, ticket, pos);
        this.lads$speed$sima$tickets.added(key, ticket.getTicketLevel(), removals);
    }
}
