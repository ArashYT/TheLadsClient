package com.thelads.core.v1_21_11.hudextras.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.thelads.core.client.gui.ToastPause;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A toast's age runs on {@link ToastPause#clock}: time spent in the Lads menu does not count. */
@Mixin(targets = "net.minecraft.client.gui.components.toasts.ToastManager$ToastInstance")
public class ToastInstanceMixin12111 {
    @ModifyExpressionValue(method = "update", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Util;getMillis()J"))
    private long lads$clock(long now) {
        return ToastPause.clock(now);
    }
}
