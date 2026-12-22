package com.thelads.core.v1_21_1.ladsapi.minigame.world.mixin;

import net.minecraft.client.DeltaTracker;
import com.thelads.core.client.ladsapi.minigame.Minigame;
import com.thelads.core.v1_21_1.ladsapi.minigame.world.WorldOverlay121;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Minigame screen overlays (fx, bars, waypoints) over the HUD; a camera shot with hide_hud drops the whole HUD and keeps only fx and bars. */
@Mixin(value = Gui.class, priority = 1100)
public abstract class MgHudMixin121 {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void lads$hideHud(GuiGraphics graphics, DeltaTracker delta, CallbackInfo ci) {
        if (!Minigame.camera.hidesHud(Minigame.now())) return;
        WorldOverlay121.draw(graphics, false);
        ci.cancel();
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void lads$overlays(GuiGraphics graphics, DeltaTracker delta, CallbackInfo ci) {
        WorldOverlay121.draw(graphics, true);
    }
}
