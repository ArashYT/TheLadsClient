package com.thelads.core.v26_2.speed.pacing.mixin;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.pacing.MouseTiming;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Watches what the game adds to its mouse sums and, before it turns the camera, swaps in the even flow. */
@SpeedMixin(feature = "pacing.mouseResample", rivals = {"ixeris"})
@Mixin(MouseHandler.class)
abstract class MouseFlowMixin {
    @Shadow @Final private Minecraft minecraft;
    @Shadow private double accumulatedDX;
    @Shadow private double accumulatedDY;
    @Shadow private boolean mouseGrabbed;
    @Unique private double lads$speed$pacing$sumX;
    @Unique private double lads$speed$pacing$sumY;

    @Inject(method = "onMove", at = @At("HEAD"))
    private void lads$speed$pacing$moveBegins(long window, double x, double y, double dx, double dy, CallbackInfo ci) {
        lads$speed$pacing$sumX = accumulatedDX;
        lads$speed$pacing$sumY = accumulatedDY;
    }

    @Inject(method = "onMove", at = @At("RETURN"))
    private void lads$speed$pacing$moveEnds(long window, double x, double y, double dx, double dy, CallbackInfo ci) {
        if (!mouseGrabbed) return;
        try {
            MouseTiming.moved(accumulatedDX - lads$speed$pacing$sumX, accumulatedDY - lads$speed$pacing$sumY);
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.PACING_MOUSE_RESAMPLE, t);
        }
    }

    @Inject(method = "handleAccumulatedMovement", at = @At("HEAD"))
    private void lads$speed$pacing$turn(CallbackInfo ci) {
        try {
            if (!MouseTiming.turning(mouseGrabbed && minecraft.player != null && minecraft.gui.screen() == null && minecraft.isWindowActive())) return;
            accumulatedDX += MouseTiming.correctionX();
            accumulatedDY += MouseTiming.correctionY();
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.PACING_MOUSE_RESAMPLE, t);
        }
    }
}
