package com.thelads.core.v1_21_1.hud.chat.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.text2speech.Narrator;
import com.thelads.core.config.PackProfile;
import com.thelads.core.v1_21_1.hud.Hud121;
import com.thelads.core.v1_21_1.hud.chat.NativeNarrator121;
import net.minecraft.client.GameNarrator;
import net.minecraft.client.NarratorStatus;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** DisableNarrator: no platform speech library, no start-up dialog, no toggle toast; Sunflower MC removes narration entirely. */
@Mixin(GameNarrator.class)
public abstract class NarratorMixin {
    @WrapOperation(method = "<init>", at = @At(value = "INVOKE", target = "Lcom/mojang/text2speech/Narrator;getNarrator()Lcom/mojang/text2speech/Narrator;"), require = 1)
    private Narrator lads$lazyPlatformNarrator(Operation<Narrator> original) {
        return NativeNarrator121.create();
    }

    @Inject(method = "checkStatus", at = @At("HEAD"), cancellable = true, require = 1)
    private void lads$disabledIsIntentional(boolean requireNarrator, CallbackInfo callback) {
        if (PackProfile.active() || Hud121.enabled("DisableNarrator")) callback.cancel();
    }

    @Inject(method = "updateNarratorStatus", at = @At("HEAD"), cancellable = true, require = 1)
    private void lads$suppressToggleToast(NarratorStatus status, CallbackInfo callback) {
        if (PackProfile.active() || Hud121.enabled("DisableNarrator")) {
            ((GameNarrator) (Object) this).clear();
            callback.cancel();
        }
    }

    @Inject(method = "getStatus", at = @At("HEAD"), cancellable = true, require = 1)
    private void lads$packForceOffStatus(CallbackInfoReturnable<NarratorStatus> cir) {
        if (PackProfile.active()) cir.setReturnValue(NarratorStatus.OFF);
    }

    @Inject(method = "isActive", at = @At("HEAD"), cancellable = true, require = 1)
    private void lads$packNeverActive(CallbackInfoReturnable<Boolean> cir) {
        if (PackProfile.active()) cir.setReturnValue(false);
    }

    @Inject(method = "sayChat", at = @At("HEAD"), cancellable = true, require = 1)
    private void lads$packDropSayChat(Component message, CallbackInfo ci) {
        if (PackProfile.active()) ci.cancel();
    }

    @Inject(method = "say", at = @At("HEAD"), cancellable = true, require = 1)
    private void lads$packDropSay(Component message, CallbackInfo ci) {
        if (PackProfile.active()) ci.cancel();
    }

    @Inject(method = "sayNow(Lnet/minecraft/network/chat/Component;)V", at = @At("HEAD"), cancellable = true, require = 1)
    private void lads$packDropSayNowComponent(Component message, CallbackInfo ci) {
        if (PackProfile.active()) ci.cancel();
    }

    @Inject(method = "sayNow(Ljava/lang/String;)V", at = @At("HEAD"), cancellable = true, require = 1)
    private void lads$packDropSayNowString(String message, CallbackInfo ci) {
        if (PackProfile.active()) ci.cancel();
    }
}
