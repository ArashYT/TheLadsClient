package com.thelads.core.v26_2.mixin;

import com.thelads.core.perf.FastClose;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws nothing once the server's loading packets are in; vanilla still closes the screen on its own tick. See {@link FastClose}. */
@Mixin(LevelLoadingScreen.class)
public abstract class LevelLoadingScreenFastCloseMixin {
    @Shadow
    private LevelLoadTracker loadTracker;

    @Inject(method = "extractBackground", at = @At("HEAD"), cancellable = true, require = 1)
    private void lads$fastCloseHideBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        if (lads$fastCloseHidden()) ci.cancel();
    }

    // Not HEAD: vanilla's narration comes first and stays.
    @Inject(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/LevelLoadTracker;statusView()Lnet/minecraft/server/level/progress/ChunkLoadStatusView;"), cancellable = true, require = 1)
    private void lads$fastCloseHideProgress(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        if (lads$fastCloseHidden()) ci.cancel();
    }

    @Unique
    private boolean lads$fastCloseHidden() {
        return FastClose.on() && ((FastClose.Tracker) this.loadTracker).lads$levelPacketsReceived();
    }
}
