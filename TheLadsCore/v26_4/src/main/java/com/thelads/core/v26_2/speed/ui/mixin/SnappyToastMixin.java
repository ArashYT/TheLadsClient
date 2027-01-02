package com.thelads.core.v26_2.speed.ui.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A toast's 600 ms slide in and out takes 1 ms. How long it stays is not touched. */
@SpeedMixin(feature = "ui.snappy")
@Mixin(targets = "net.minecraft.client.gui.components.toasts.ToastManager$ToastInstance")
public abstract class SnappyToastMixin {
    @ModifyExpressionValue(method = {"calculateVisiblePortion", "update"}, at = @At(value = "CONSTANT", args = "floatValue=600.0"))
    private float lads$speed$ui$slideLength(float millis) {
        return SpeedFeature.UI_SNAPPY.on() ? 1.0F : millis;
    }

    @ModifyExpressionValue(method = "update", at = @At(value = "CONSTANT", args = "longValue=600"))
    private long lads$speed$ui$slideEnd(long millis) {
        return SpeedFeature.UI_SNAPPY.on() ? 1L : millis;
    }
}
