package com.thelads.core.v1_21_1.hudextras.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.thelads.core.client.gui.ToastPause;
import com.thelads.core.v1_21_1.hudextras.ToastSlot121;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** A toast's age runs on {@link ToastPause#clock}: time spent in the Lads menu does not count. */
@Mixin(targets = "net.minecraft.client.gui.components.toasts.ToastComponent$ToastInstance")
public class ToastInstanceMixin121 implements ToastSlot121 {
    @Shadow @Final @Mutable int index;
    @Shadow @Final int slotCount;

    @Override public int lads$slot() { return index; }
    @Override public int lads$slots() { return slotCount; }
    @Override public void lads$setSlot(int slot) { index = slot; }

    @ModifyExpressionValue(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/Util;getMillis()J"))
    private long lads$clock(long now) {
        return ToastPause.clock(now);
    }
}
