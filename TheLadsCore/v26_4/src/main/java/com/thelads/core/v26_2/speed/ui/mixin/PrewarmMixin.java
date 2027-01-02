package com.thelads.core.v26_2.speed.ui.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.ui.Prewarm;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The last moment of "Loading terrain". Vanilla still decides when that is; the screen is never closed early. The "player loaded"
 * packet leaves later in the same tick and so waits for this work: a network feature.
 */
@SpeedMixin(feature = "ui.prewarm")
@Mixin(LevelLoadingScreen.class)
public abstract class PrewarmMixin {
    @Inject(method = "onClose", at = @At("HEAD"))
    private void lads$speed$ui$prewarm(CallbackInfo ci) {
        Prewarm.behindLoadingScreen();
    }
}
