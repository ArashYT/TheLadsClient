package com.thelads.core.v1_21_1.hud.chat.mixin;

import com.thelads.core.config.PackProfile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Sunflower MC: keep Jade's TTS config permanently off so neither narration nor TTS hints ever trigger. */
@Pseudo
@Mixin(targets = "snownee.jade.impl.config.WailaConfig$ConfigGeneral", remap = false)
public abstract class PackJadeConfigNarratorMixin {
    @Inject(method = "shouldEnableTextToSpeech", at = @At("HEAD"), cancellable = true, require = 0)
    private void lads$packForceJadeTtsOff(CallbackInfoReturnable<Boolean> cir) {
        if (PackProfile.active()) cir.setReturnValue(false);
    }

    @Inject(method = "toggleTTS", at = @At("HEAD"), cancellable = true, require = 0)
    private void lads$packBlockJadeToggleTts(CallbackInfo ci) {
        if (PackProfile.active()) ci.cancel();
    }
}
