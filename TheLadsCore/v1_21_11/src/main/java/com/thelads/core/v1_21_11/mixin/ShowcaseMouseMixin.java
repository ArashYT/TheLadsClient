package com.thelads.core.v1_21_11.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import com.thelads.core.v1_21_11.showcase.ShowcaseDirector12111;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Showcase director: the recording game never grabs or warps the OS mouse (it would yank the owner's cursor to an off-screen window). */
@Mixin(InputConstants.class)
public abstract class ShowcaseMouseMixin {
    @Inject(method = {"grabMouse", "releaseMouse"}, at = @At("HEAD"), cancellable = true)
    private static void lads$keepRealMouse(CallbackInfo ci) {
        if (ShowcaseDirector12111.isActive()) ci.cancel();
    }
}
