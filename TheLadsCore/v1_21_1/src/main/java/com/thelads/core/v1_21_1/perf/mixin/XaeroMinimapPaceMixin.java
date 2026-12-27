package com.thelads.core.v1_21_1.perf.mixin;

import com.thelads.core.v1_21_1.perf.JoinSmooth121;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Paces Xaero's Minimap chunk color scanning ({@code MinimapWriter.onRender}) during the 20s post-join
 * window ({@link JoinSmooth121}) so initial chunk arrival does not cause render-thread stalls. Always allows
 * the first call after join/dimension change so world-change state initializes immediately, then runs at
 * 20 Hz (50 ms) for 20 seconds and returns to vanilla cadence afterwards.
 *
 * <p>Kill switch: {@code -Dlads.xaeroMinimapPace=false} (also respects {@code -Dlads.joinSmooth=false}).
 * Pseudo: no Xaero's Minimap, no-op.
 */
@Pseudo
@Mixin(targets = "xaero.common.minimap.write.MinimapWriter", remap = false)
public class XaeroMinimapPaceMixin {
    @Unique private static final boolean PACE = Boolean.parseBoolean(System.getProperty("lads.xaeroMinimapPace", "true"));
    @Unique private static long lads$next;
    @Unique private static int lads$lastGen = -1;

    @Inject(method = "onRender", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void lads$paceJoinScan(CallbackInfo ci) {
        if (!PACE) return;
        long interval = JoinSmooth121.xaeroMinimapIntervalNanos();
        if (interval <= 0L) return;
        long now = System.nanoTime();
        int gen = JoinSmooth121.generation();
        if (gen != lads$lastGen) {
            lads$lastGen = gen;
            lads$next = now + interval;
            return; // allow first call after join/respawn so prevWorld & highlight handler initialize immediately
        }
        if (now - lads$next < 0L) {
            ci.cancel();
            return;
        }
        lads$next = now + interval;
    }
}
