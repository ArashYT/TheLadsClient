package com.thelads.core.v26_2.speed.pacing.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.pacing.WorkerLimit;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@SpeedMixin(feature = "pacing.limitWorkers")
@Mixin(Minecraft.class)
abstract class WorkerLimitMixin {
    @Inject(method = "runTick", at = @At("HEAD"))
    private void lads$speed$pacing$workerLimit(boolean advance, CallbackInfo ci) {
        WorkerLimit.frame(((Minecraft) (Object) this).level != null);
    }
}
