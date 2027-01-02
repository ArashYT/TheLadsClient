package com.thelads.core.v26_2.speed.pacing.mixin;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import net.minecraft.client.Camera;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Every frame wakes the sound thread to say where the ears are. Sound is mixed in far longer blocks: every 8 ms is enough. */
@SpeedMixin(feature = "pacing.soundListener")
@Mixin(SoundEngine.class)
abstract class SoundListenerMixin {
    @Unique private static final long lads$speed$pacing$LISTENER_GAP = 8_000_000L;
    @Unique private long lads$speed$pacing$listenerTold = System.nanoTime() - lads$speed$pacing$LISTENER_GAP;

    @Inject(method = "updateSource", at = @At("HEAD"), cancellable = true)
    private void lads$speed$pacing$listenerRate(Camera camera, CallbackInfo ci) {
        if (!SpeedFeature.PACING_SOUND_LISTENER.on()) return;
        long now = System.nanoTime();
        if (now - lads$speed$pacing$listenerTold < lads$speed$pacing$LISTENER_GAP) ci.cancel();
        else lads$speed$pacing$listenerTold = now;
    }
}
