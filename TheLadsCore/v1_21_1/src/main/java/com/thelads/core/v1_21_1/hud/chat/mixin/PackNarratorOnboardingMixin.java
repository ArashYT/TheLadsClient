package com.thelads.core.v1_21_1.hud.chat.mixin;

import com.thelads.core.config.PackProfile;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Sunflower MC: never show or speak the first-launch Accessibility / Narrator onboarding popup. */
@Mixin(AccessibilityOnboardingScreen.class)
public abstract class PackNarratorOnboardingMixin {
    @Shadow @Final private Options options;
    @Shadow @Final private Runnable onClose;

    @Inject(method = "handleInitialNarrationDelay", at = @At("HEAD"), cancellable = true, require = 1)
    private void lads$packSkipOnboardingNarration(CallbackInfo ci) {
        if (PackProfile.active()) ci.cancel();
    }

    @Inject(method = "init", at = @At("HEAD"), cancellable = true, require = 1)
    private void lads$packSkipOnboardingScreen(CallbackInfo ci) {
        if (!PackProfile.active()) return;
        if (this.options != null) this.options.onboardAccessibility = false;
        if (this.onClose != null) this.onClose.run();
        ci.cancel();
    }
}
