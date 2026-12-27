package com.thelads.core.v1_21_1.cosmetics.anim.mixin;

import com.thelads.core.v1_21_1.cosmetics.anim.EmoteAnim121;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * First-Person Model (FPM) compatibility when configured in look-down mode (vanillaHandsMode = ALL, dynamicMode = true):
 * while the local player plays a Lads Emote, keep FPM's third-person arms/items visible even when looking straight ahead,
 * and suppress vanilla first-person hands so they never clash or double-render.
 */
@Pseudo
@Mixin(targets = "dev.tr7zw.firstperson.LogicHandler", remap = false)
public class EmoteFpmCompatMixin121 {
    @Inject(method = "lookingDown()Z", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void lads$showEmotingArms(CallbackInfoReturnable<Boolean> cir) {
        if (EmoteAnim121.isLocalEmoting() && EmoteAnim121.isFpmBodyActive()) cir.setReturnValue(true);
    }

    @Inject(method = "dynamicHandsEnabled()Z", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void lads$noDynamicArmTiltDuringEmote(CallbackInfoReturnable<Boolean> cir) {
        if (EmoteAnim121.isLocalEmoting() && EmoteAnim121.isFpmBodyActive()) cir.setReturnValue(false);
    }

    @Inject(method = "showVanillaHands()Z", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void lads$hideVanillaHandsDuringEmote(CallbackInfoReturnable<Boolean> cir) {
        if (EmoteAnim121.isLocalEmoting() && EmoteAnim121.isFpmBodyActive()) cir.setReturnValue(false);
    }
}
