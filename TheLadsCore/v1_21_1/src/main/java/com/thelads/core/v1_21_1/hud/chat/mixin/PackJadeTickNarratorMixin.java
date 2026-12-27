package com.thelads.core.v1_21_1.hud.chat.mixin;

import com.thelads.core.config.PackProfile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Sunflower MC: block Jade's direct text2speech narrator calls. */
@Pseudo
@Mixin(targets = "snownee.jade.overlay.WailaTickHandler", remap = false)
public abstract class PackJadeTickNarratorMixin {
    @Inject(method = "narrate", at = @At("HEAD"), cancellable = true, require = 0)
    private static void lads$packBlockJadeNarrate(@Coerce Object tooltip, boolean onlyIfChanged, CallbackInfo ci) {
        if (PackProfile.active()) ci.cancel();
    }
}
