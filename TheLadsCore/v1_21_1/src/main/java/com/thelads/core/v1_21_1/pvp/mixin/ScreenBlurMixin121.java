package com.thelads.core.v1_21_1.pvp.mixin;

import com.thelads.core.v1_21_1.pvp.ScreenEffects121;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Menu Blur: a menu's background starts (before vanilla's dim) with the world and HUD behind it blurred. Chat draws none. */
@Mixin(Screen.class)
public abstract class ScreenBlurMixin121 {
    @Shadow protected Minecraft minecraft;

    // renderTransparentBackground too: 1.21.1's inventories dim with it and never reach Screen.renderBackground.
    @Inject(method = "renderBackground(Lnet/minecraft/client/gui/GuiGraphics;IIF)V", at = @At("HEAD"))
    private void lads$menuBlur(GuiGraphics graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        if (minecraft != null) ScreenEffects121.menuBackground(minecraft, (Screen) (Object) this, graphics);
    }

    @Inject(method = "renderTransparentBackground(Lnet/minecraft/client/gui/GuiGraphics;)V", at = @At("HEAD"))
    private void lads$dimBlur(GuiGraphics graphics, CallbackInfo ci) {
        if (minecraft != null) ScreenEffects121.menuBackground(minecraft, (Screen) (Object) this, graphics);
    }

    /** 1.21.1 has a menu blur of its own: in a world Menu Blur's toggles decide instead, and the two never stack. */
    @Inject(method = "renderBlurredBackground(F)V", at = @At("HEAD"), cancellable = true)
    private void lads$vanillaBlur(float partialTick, CallbackInfo ci) {
        if (minecraft != null && ScreenEffects121.replacesVanillaBlur(minecraft)) ci.cancel();
    }
}
