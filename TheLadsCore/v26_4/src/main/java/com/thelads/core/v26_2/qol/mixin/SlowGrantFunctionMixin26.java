package com.thelads.core.v26_2.qol.mixin;

import com.thelads.core.v26_2.qol.SlowGrant26;
import net.minecraft.commands.execution.ExecutionContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Ends a reward function that holds the server tick for seconds during a slow grant: its command budget is used up. */
@Mixin(ExecutionContext.class)
abstract class SlowGrantFunctionMixin26 {
    @Shadow private int commandQuota;

    @Inject(method = "incrementCost", at = @At("HEAD"), require = 0)
    private void lads$cutLongRewardFunction(CallbackInfo ci) {
        if (SlowGrant26.overdue()) commandQuota = 0;
    }
}
