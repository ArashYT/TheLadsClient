package com.thelads.core.v1_21_11.mixin;

import com.thelads.core.v1_21_11.showcase.ShowcaseDirector12111;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Showcase director only: its drawn mouse cursor on top of every screen, so menu videos show the mouse travel and click. */
@Mixin(Screen.class)
public abstract class ShowcaseOverlayMixin {
    @Inject(method = "extractRenderStateWithTooltipAndSubtitles", at = @At("TAIL"))
    private void lads$showcaseCursor(GuiGraphics g, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        ShowcaseDirector12111.drawCursor(g);
    }
}
