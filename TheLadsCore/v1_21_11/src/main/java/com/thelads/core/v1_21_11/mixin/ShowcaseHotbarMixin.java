package com.thelads.core.v1_21_11.mixin;

import com.thelads.core.v1_21_11.showcase.ShowcaseDirector12111;
import net.minecraft.client.gui.Gui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Showcase director `hotbar off`: a widget take hides only the vanilla hotbar (and its item name). */
@Mixin(Gui.class)
public abstract class ShowcaseHotbarMixin {
    @Inject(method = {"extractItemHotbar", "extractSelectedItemName"}, at = @At("HEAD"), cancellable = true)
    private void lads$showcaseHotbar(CallbackInfo ci) {
        if (ShowcaseDirector12111.hideHotbar) ci.cancel();
    }
}
