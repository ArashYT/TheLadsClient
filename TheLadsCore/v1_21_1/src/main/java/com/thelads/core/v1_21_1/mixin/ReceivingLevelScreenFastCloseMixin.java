package com.thelads.core.v1_21_1.mixin;

import com.thelads.core.perf.FastClose;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws nothing once the server's loading packets are in; vanilla still closes the screen on its own tick. See {@link FastClose}.
 * The background needs no inject of its own: 1.21.1 draws it from render().
 */
@Mixin(ReceivingLevelScreen.class)
public abstract class ReceivingLevelScreenFastCloseMixin implements FastClose.Waiting {
    @Unique private boolean lads$packetsReceived;

    @Override
    public void lads$markLevelPacketsReceived() {
        lads$packetsReceived = true;
    }

    @Inject(method = "render", at = @At("HEAD"), cancellable = true, require = 1)
    private void lads$fastCloseHideScreen(GuiGraphics graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        if (lads$packetsReceived && FastClose.on()) ci.cancel();
    }
}
