package com.thelads.core.v1_21_1.hud.chat.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import com.thelads.core.config.PackProfile;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Sunflower MC: unbind Jade's narrate key and drain any queued clicks so neither TTS nor TTS hint messages fire. */
@Pseudo
@Mixin(targets = "snownee.jade.JadeClient", remap = false)
public abstract class PackJadeClientNarratorMixin {
    @Shadow(remap = false) public static KeyMapping narrate;

    @Inject(method = "init", at = @At("TAIL"), require = 0)
    private static void lads$packUnbindJadeNarrate(CallbackInfo ci) {
        if (PackProfile.active() && narrate != null) narrate.setKey(InputConstants.UNKNOWN);
    }

    @Inject(method = "onKeyPressed", at = @At("HEAD"), require = 0)
    private static void lads$packDrainJadeNarrateKey(int action, CallbackInfo ci) {
        if (PackProfile.active() && narrate != null) {
            while (narrate.consumeClick()) { }
        }
    }
}
