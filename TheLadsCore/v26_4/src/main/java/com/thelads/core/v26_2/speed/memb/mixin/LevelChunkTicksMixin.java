package com.thelads.core.v26_2.speed.memb.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.minecraft.world.ticks.SavedTick;
import net.minecraft.world.ticks.ScheduledTick;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A loaded chunk holds its waiting ticks twice: as saved, and in a lookup set. Most loaded chunks never tick, so the
 * set is filled when something first asks it, adds to it, or the chunk starts ticking.
 */
@SpeedMixin(feature = "mem.waitingTicks", rivals = {"lithium", "moonrise"})
@Mixin(LevelChunkTicks.class)
public abstract class LevelChunkTicksMixin<T> {
    @Shadow private List<SavedTick<T>> pendingTicks;
    @Shadow @Final private Set<ScheduledTick<?>> ticksPerPosition;
    @Unique private volatile boolean lads$speed$memb$unindexed;

    @ModifyExpressionValue(method = "<init>(Ljava/util/List;)V", at = @At(value = "INVOKE", target = "Ljava/util/List;iterator()Ljava/util/Iterator;"))
    private Iterator<SavedTick<T>> lads$speed$memb$skipIndex(Iterator<SavedTick<T>> ticks) {
        if (!SpeedFeature.MEM_WAITING_TICKS.on() || !ticks.hasNext()) return ticks;
        lads$speed$memb$unindexed = true;
        return Collections.emptyIterator();
    }

    @Unique
    private synchronized void lads$speed$memb$index() {
        if (!lads$speed$memb$unindexed) return;
        for (SavedTick<T> tick : pendingTicks) ticksPerPosition.add(ScheduledTick.probe(tick.type(), tick.pos()));
        lads$speed$memb$unindexed = false;
    }

    @Inject(method = "schedule", at = @At("HEAD"), require = 1)
    private void lads$speed$memb$beforeSchedule(ScheduledTick<T> tick, CallbackInfo ci) {
        if (lads$speed$memb$unindexed) lads$speed$memb$index();
    }

    @Inject(method = "hasScheduledTick", at = @At("HEAD"), require = 1)
    private void lads$speed$memb$beforeLookup(BlockPos pos, T type, CallbackInfoReturnable<Boolean> cir) {
        if (lads$speed$memb$unindexed) lads$speed$memb$index();
    }

    @Inject(method = "unpack", at = @At("HEAD"), require = 1)
    private void lads$speed$memb$beforeUnpack(long currentTick, CallbackInfo ci) {
        if (lads$speed$memb$unindexed) lads$speed$memb$index();
    }
}
