package com.thelads.core.v1_21_1.perf.mixin;

import com.thelads.core.v1_21_1.perf.JoinSmooth121;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Paces Xaero's World Map {@code MapProcessor.onRenderProcess} on the render thread:
 * - During the 20s post-join window ({@link JoinSmooth121}), runs every 50 ms (20 Hz) while the full map
 *   screen is closed so initial chunk arrival does not stall the render thread.
 * - After the join window, runs every 4 ms (250 Hz), keeping full speed when the map screen is open.
 *
 * <p>Kill switch: {@code -Dlads.xaeroMapPace=false} (join-window pacing also respects {@code -Dlads.joinSmooth=false}).
 * Pseudo: no World Map, no-op.
 */
@Pseudo
@Mixin(targets = "xaero.map.MapProcessor", remap = false)
public class XaeroWorldMapPaceMixin {
    @Unique private static final boolean PACE = Boolean.parseBoolean(System.getProperty("lads.xaeroMapPace", "true"));
    @Unique private static long lads$next;
    @Unique private static int lads$lastGen = -1;

    @Inject(method = "onRenderProcess", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void lads$pace(Minecraft mc, CallbackInfo ci) {
        if (!PACE) return;
        var screen = mc.screen;
        if (screen != null && screen.getClass().getName().startsWith("xaero.map.")) return;
        long now = System.nanoTime();
        int gen = JoinSmooth121.generation();
        if (gen != lads$lastGen) {
            lads$lastGen = gen;
            lads$next = now + JoinSmooth121.xaeroWorldMapIntervalNanos();
            return; // always allow the first call after join/dimension change
        }
        if (now - lads$next < 0L) { ci.cancel(); return; }
        lads$next = now + JoinSmooth121.xaeroWorldMapIntervalNanos();
    }
}
