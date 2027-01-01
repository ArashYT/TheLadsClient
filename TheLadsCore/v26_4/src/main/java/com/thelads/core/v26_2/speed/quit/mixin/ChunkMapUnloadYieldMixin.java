package com.thelads.core.v26_2.speed.quit.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import java.util.Queue;
import java.util.function.BooleanSupplier;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Method by vancevoj (Antimatter), rebuilt for Lads. A stopping server has unlimited time, so ChunkMap.processUnloads runs
 * its queue until it is empty; an unload that puts itself back keeps it there, and the server thread never gets to the
 * queued generation work that unload waits for. While closing, one pass runs about what was queued when it began and then
 * returns. The unloads stay queued, so hasWork stays true and the server still waits for every save.
 */
@SpeedMixin(feature = "quit.unload", rivals = {"c2me", "moonrise"})
@Mixin(ChunkMap.class)
abstract class ChunkMapUnloadYieldMixin {
    /** Extra unloads per pass beyond the queue's size at its start. */
    @Unique private static final int lads$speed$quit$SPARE = 64;

    @Shadow @Final private ServerLevel level;
    @Shadow @Final private Queue<Runnable> unloadQueue;
    @Unique private int lads$speed$quit$left = Integer.MAX_VALUE;

    @Inject(method = "processUnloads(Ljava/util/function/BooleanSupplier;)V", at = @At("HEAD"))
    private void lads$speed$quit$startPass(BooleanSupplier haveTime, CallbackInfo ci) {
        lads$speed$quit$left = Integer.MAX_VALUE;
        try {
            if (SpeedFeature.QUIT_UNLOAD.on() && !level.getServer().isRunning()) {
                lads$speed$quit$left = unloadQueue.size() + lads$speed$quit$SPARE;
            }
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.QUIT_UNLOAD, t);
        }
    }

    @WrapOperation(method = "processUnloads(Ljava/util/function/BooleanSupplier;)V",
        at = @At(value = "INVOKE", target = "Ljava/util/function/BooleanSupplier;getAsBoolean()Z"))
    private boolean lads$speed$quit$yield(BooleanSupplier haveTime, Operation<Boolean> original) {
        boolean more = original.call(haveTime);
        if (!more || lads$speed$quit$left == Integer.MAX_VALUE) return more;
        return lads$speed$quit$left-- > 0;
    }
}
