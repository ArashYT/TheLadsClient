package com.thelads.core.v26_2.speed.pacing.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.pacing.ExactClock;
import com.thelads.core.v26_2.speed.pacing.ExactTimer;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The game counts its ticks itself; only what the frame shows is set afterwards. Replay mods drive this clock themselves. */
@SpeedMixin(feature = "pacing.exactClock", rivals = {"flashback", "replaymod"})
@Mixin(Minecraft.class)
abstract class ExactClockMixin {
    @Inject(method = "runTick", at = @At("HEAD"))
    private void lads$speed$pacing$clockBegin(boolean advance, CallbackInfo ci) {
        ExactClock.begin();
    }

    @WrapOperation(method = "runTick", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/DeltaTracker$Timer;advanceGameTime(J)I"))
    private int lads$speed$pacing$clockGame(DeltaTracker.Timer timer, long millis, Operation<Integer> original) {
        // The timer's half can be missing (another mod, an old class cache): then all stays the game's own.
        if (!((Object) timer instanceof ExactTimer exact)) return original.call(timer, millis);
        exact.lads$speed$pacing$restore();
        int ticks = original.call(timer, millis);
        ExactClock.ticksCounted(exact, ticks, ((Minecraft) (Object) this).options.enableVsync().get());
        return ticks;
    }

    @WrapOperation(method = "renderFrame", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/DeltaTracker$Timer;advanceRealTime(J)V"))
    private void lads$speed$pacing$clockReal(DeltaTracker.Timer timer, long millis, Operation<Void> original) {
        original.call(timer, millis);
        if ((Object) timer instanceof ExactTimer exact) ExactClock.realTimeCounted(exact);
    }

    @Inject(method = "renderFrame", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;endFrame()V"))
    private void lads$speed$pacing$clockPresent(boolean advance, CallbackInfo ci) {
        ExactClock.present();
    }
}
