package com.thelads.core.v1_21_1.mixin;

import com.thelads.core.client.HypixelSafetyManager;
import com.thelads.core.v1_21_1.compat.PackModGate;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Item Use Delay Fixer zeroes the delay at TAIL; priority 2000 runs after it and puts vanilla's 4 ticks back. */
@Mixin(value = Minecraft.class, priority = 2000)
public abstract class PackUseDelayGateMixin {
    @Shadow private int rightClickDelay;

    @Inject(method = "startUseItem", at = @At("TAIL"))
    private void lads$gateUseDelay(CallbackInfo ci) {
        if (PackModGate.USE_DELAY && rightClickDelay == 0 && !HypixelSafetyManager.isTrustedServer()) rightClickDelay = 4;
    }
}
