package com.thelads.core.v26_2.speed.pacing.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.pacing.BackgroundPriority;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@SpeedMixin(feature = "pacing.threadHygiene")
@Mixin(Minecraft.class)
abstract class BackgroundPriorityMixin {
    @Inject(method = "run()V", at = @At("HEAD"))
    private void lads$speed$pacing$backgroundPriority(CallbackInfo ci) {
        BackgroundPriority.start();
    }
}
