package com.thelads.core.v26_2.speed.pacing.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.pacing.SpeedGovernor;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The marks of a frame: it begins, is drawn, goes to the graphics card, is handed to the screen. */
@SpeedMixin(feature = "pacing.governor")
@Mixin(Minecraft.class)
abstract class GovernorMarksMixin {
    @Inject(method = "runTick", at = @At("HEAD"))
    private void lads$speed$pacing$governorBegin(boolean advance, CallbackInfo ci) {
        SpeedGovernor.begin(((Minecraft) (Object) this).options.enableVsync().get());
    }

    /** Where the game starts its own timer query: the screen's next image is there. */
    @Inject(method = "renderFrame", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/DeltaTracker$Timer;advanceRealTime(J)V"))
    private void lads$speed$pacing$governorDraw(boolean advance, CallbackInfo ci) {
        SpeedGovernor.drawing();
    }

    @Inject(method = "renderFrame", at = @At(value = "INVOKE",
        target = "Lcom/mojang/renderpearl/api/commands/CommandEncoder;submit()V"))
    private void lads$speed$pacing$governorSubmit(boolean advance, CallbackInfo ci) {
        SpeedGovernor.submit();
    }

    @Inject(method = "renderFrame", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;endFrame()V"))
    private void lads$speed$pacing$governorPresent(boolean advance, CallbackInfo ci) {
        SpeedGovernor.present();
    }
}
