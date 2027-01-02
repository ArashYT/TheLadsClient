package com.thelads.core.v26_2.speed.ui.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.ui.InstantKeys;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** After a frame's ticks, before its drawing. */
@SpeedMixin(feature = "ui.instantKeys")
@Mixin(Minecraft.class)
public abstract class InstantKeysMixin {
    @Inject(method = "renderFrame", at = @At("HEAD"))
    private void lads$speed$ui$screenKeys(boolean advanceGameTime, CallbackInfo ci) {
        if (advanceGameTime) InstantKeys.beforeFrame((Minecraft) (Object) this);
    }
}
