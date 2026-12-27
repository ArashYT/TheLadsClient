package com.thelads.core.v1_21_1.hud.chat.mixin;

import com.thelads.core.config.PackProfile;
import java.util.Arrays;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.options.AccessibilityOptionsScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Sunflower MC: remove Narrator and Narrator Hotkey buttons from Accessibility Settings. */
@Mixin(AccessibilityOptionsScreen.class)
public abstract class PackNarratorAccessibilityScreenMixin {
    @Inject(method = "options", at = @At("RETURN"), cancellable = true, require = 1)
    private static void lads$packHideNarratorAccessibilityOptions(Options options, CallbackInfoReturnable<OptionInstance<?>[]> cir) {
        if (!PackProfile.active()) return;
        OptionInstance<?> narrator = options.narrator();
        OptionInstance<?> hotkey = options.narratorHotkey();
        cir.setReturnValue(Arrays.stream(cir.getReturnValue())
            .filter(o -> o != narrator && o != hotkey)
            .toArray(OptionInstance<?>[]::new));
    }
}
