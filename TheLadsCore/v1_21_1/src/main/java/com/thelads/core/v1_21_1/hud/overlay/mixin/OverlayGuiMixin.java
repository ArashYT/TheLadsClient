package com.thelads.core.v1_21_1.hud.overlay.mixin;

import net.minecraft.client.DeltaTracker;
import com.thelads.core.v1_21_1.hud.overlay.Crosshair121;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Crosshair Tweaks replaces vanilla's crosshair (also called by Forge's CROSSHAIR overlay). The Action Bar module takes the action bar
 * where it is set (Forge's RECORD_OVERLAY then has none to draw).
 */
@Mixin(Gui.class)
public class OverlayGuiMixin {
    @Shadow private int overlayMessageTime;

    @Inject(method = "renderCrosshair(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/DeltaTracker;)V", at = @At("HEAD"), cancellable = true)
    private void lads$crosshair(GuiGraphics graphics, DeltaTracker delta, CallbackInfo callback) {
        if (com.thelads.core.client.ladsapi.ServerSettings.hideCrosshair()) { callback.cancel(); return; }
        if (!Crosshair121.active()) return;
        Crosshair121.renderInHud(graphics);
        callback.cancel();
    }

    // With the Action Bar module on, vanilla still stores the message (other features and mods read it); only its timer is zeroed so vanilla never draws it.
    @Inject(method = "setOverlayMessage", at = @At("RETURN"))
    private void lads$actionBar(Component message, boolean animate, CallbackInfo callback) {
        if (com.thelads.core.client.hud.ActionBar.set(message, animate)) overlayMessageTime = 0;
    }

    @Inject(method = "tick()V", at = @At("HEAD"))
    private void lads$actionBarTick(CallbackInfo callback) {
        com.thelads.core.client.hud.ActionBar.tick();
    }
}
