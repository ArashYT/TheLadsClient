package com.thelads.core.v26_2.speed.pacing.mixin;

import com.mojang.blaze3d.platform.SDLEventHandler;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.pacing.MouseTiming;
import org.lwjgl.sdl.SDL_Event;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** When a mouse report was made. The game handles it before this method returns, as we are on its own thread. */
@SpeedMixin(feature = "pacing.mouseResample", rivals = {"ixeris"})
@Mixin(SDLEventHandler.class)
abstract class MouseReportTimeMixin {
    @Inject(method = "handleMouseMotionEvent", at = @At("HEAD"))
    private void lads$speed$pacing$reportStarts(SDL_Event event, CallbackInfo ci) {
        try {
            MouseTiming.reportStarts(event.motion().timestamp());
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.PACING_MOUSE_RESAMPLE, t);
        }
    }

    @Inject(method = "handleMouseMotionEvent", at = @At("RETURN"))
    private void lads$speed$pacing$reportEnds(SDL_Event event, CallbackInfo ci) {
        MouseTiming.reportEnds();
    }
}
