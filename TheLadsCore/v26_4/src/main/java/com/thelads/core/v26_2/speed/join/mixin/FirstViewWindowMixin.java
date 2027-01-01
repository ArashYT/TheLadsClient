package com.thelads.core.v26_2.speed.join.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.join.FirstView;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Start and end of the wait for a world, for {@link FirstView}. */
@SpeedMixin(feature = "join.firstView", rivals = {"sodium", "embeddium", "vulkanmod", "nvidium"})
@Mixin(LevelLoadTracker.class)
abstract class FirstViewWindowMixin {
    @Inject(method = "startClientLoad", at = @At("HEAD"))
    private void lads$speed$join$waiting(CallbackInfo ci) {
        FirstView.waiting();
    }

    @Inject(method = "isLevelReady", at = @At("RETURN"))
    private void lads$speed$join$arrived(CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ()) FirstView.arrived();
    }
}
