package com.thelads.core.v1_21_1.game.mixin;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * VividMotion poses the arms on every PlayerModel.setupAnim, also the one the first-person empty hand is drawn with, which moves the
 * hand off vanilla's place. That call is the one with every animation input zero (PlayerRenderer.renderHand): leave it alone.
 */
@Pseudo
@Mixin(targets = "com.vividmotion.client.VividMotionEngine", remap = false)
public abstract class VividMotionHandMixin121 {
    @Inject(method = "applyLimbAnimations", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void lads$vanillaHand(PlayerModel<?> model, AbstractClientPlayer player, float limbSwing, float limbSwingAmount,
            float age, float headYaw, float headPitch, CallbackInfo ci) {
        if (limbSwing == 0 && limbSwingAmount == 0 && age == 0 && headYaw == 0 && headPitch == 0) ci.cancel();
    }
}
