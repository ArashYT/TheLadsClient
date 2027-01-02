package com.thelads.core.v26_2.speed.sima.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.sima.TicketRemovals;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.List;
import net.minecraft.server.level.Ticket;
import net.minecraft.world.level.TicketStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Counts ticket removals and ageing (which is a removal pass too) for {@link ServerChunkCacheAccessMixin}. */
@SpeedMixin(feature = "sim.chunkAccess", rivals = {"lithium", "c2me", "moonrise", "vmp", "servercore"})
@Mixin(TicketStorage.class)
public class TicketStorageRemovalsMixin implements TicketRemovals {
    @Unique
    private long lads$speed$sima$removals;

    @Override
    public long lads$speed$sima$removals() {
        return this.lads$speed$sima$removals;
    }

    // Counted before and after, so that a ticket added from inside the pass is not trusted afterwards either.
    @WrapMethod(method = "removeTicketIf")
    private void lads$speed$sima$countPass(TicketStorage.TicketPredicate predicate,
            Long2ObjectOpenHashMap<List<Ticket>> removed, Operation<Void> original) {
        this.lads$speed$sima$removals++;
        try {
            original.call(predicate, removed);
        } finally {
            this.lads$speed$sima$removals++;
        }
    }

    @WrapMethod(method = "removeTicket(JLnet/minecraft/server/level/Ticket;)Z")
    private boolean lads$speed$sima$countOne(long key, Ticket ticket, Operation<Boolean> original) {
        this.lads$speed$sima$removals++;
        try {
            return original.call(key, ticket);
        } finally {
            this.lads$speed$sima$removals++;
        }
    }
}
