package com.thelads.core.v26_2.speed.ui.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.ui.JoinPrefetch;
import net.minecraft.client.gui.screens.TitleScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@SpeedMixin(feature = "ui.joinPrefetch")
@Mixin(TitleScreen.class)
public abstract class JoinPrefetchMixin {
    @Inject(method = "init()V", at = @At("TAIL"))
    private void lads$speed$ui$prefetch(CallbackInfo ci) {
        JoinPrefetch.start();
    }
}
