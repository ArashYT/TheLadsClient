package com.thelads.core.v1_20_1.mixin;

import com.thelads.core.perf.FastClose;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws nothing once the server's loading packets are in; vanilla still closes the screen on its own tick. See {@link FastClose}. */
@Mixin(ReceivingLevelScreen.class)
public abstract class ReceivingLevelScreenFastCloseMixin {
    @Shadow
    private boolean loadingPacketsReceived;

    @Inject(method = "render", at = @At("HEAD"), cancellable = true, require = 1)
    private void lads$fastCloseHideScreen(GuiGraphics graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        if (this.loadingPacketsReceived && FastClose.on()) ci.cancel();
    }
}
