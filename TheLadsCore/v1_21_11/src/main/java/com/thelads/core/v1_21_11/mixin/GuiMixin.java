package com.thelads.core.v1_21_11.mixin;


import com.thelads.core.client.hud.HudManager;
import com.thelads.core.v1_21_11.adapter.GuiGraphicsLadsAdapter;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.Gui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
public class GuiMixin {

    @Inject(method = "render(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/DeltaTracker;)V",
        at = @At("TAIL"), require = 1)
    private void onExtractRenderState(GuiGraphics g, DeltaTracker tickDelta, CallbackInfo ci) {
        com.thelads.core.v1_21_11.feature.NativeAutohide.renderLadsHud(g);
        // The social toasts, top right (with a screen open: drawn over it, SocialBridge12111.registerToasts)
        if (!com.thelads.core.client.social.ui.SocialToasts.isEmpty() && Minecraft.getInstance().screen == null) {
            com.thelads.core.client.social.ui.SocialToasts.render(new GuiGraphicsLadsAdapter(g, Minecraft.getInstance().font),
                g.guiWidth(), g.guiHeight(), -1, -1);
        }
    }
}
