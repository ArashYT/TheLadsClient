package com.thelads.core.v26_2.speed.ui.mixin;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The startup hand-over to the title screen takes 0.5 s instead of 2 s. The fade's clock runs four times as fast (its start is
 * moved back), so vanilla's drawing and the Lads loading screen, which both read that start, stay in step. Resource reloads
 * (fadeIn) keep their timing.
 */
@SpeedMixin(feature = "ui.bootFade")
@Mixin(LoadingOverlay.class)
public abstract class BootFadeMixin {
    @Shadow @Final private boolean fadeIn;
    @Shadow private long fadeOutStart;

    /** When the fade really started; 0 until it does. */
    @Unique
    private long lads$speed$ui$fadeBegan;

    @Inject(method = "update", at = @At("HEAD"))
    private void lads$speed$ui$hurryFade(DeltaTracker delta, CallbackInfo ci) {
        if (fadeIn || fadeOutStart == -1L || !SpeedFeature.UI_BOOT_FADE.on()) return;
        if (lads$speed$ui$fadeBegan == 0L) lads$speed$ui$fadeBegan = fadeOutStart;
        long now = Util.getMillis();
        fadeOutStart = now - (now - lads$speed$ui$fadeBegan) * 4L;
    }
}
