package com.thelads.core.v1_20_1.hudextras.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.List;
import net.minecraft.client.tutorial.Tutorial;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * BadOptimizations cancels the whole tutorial tick outside the demo, and with it the clock of the timed toasts: "Social Interactions"
 * (first server a player joins) then stayed up until the game closed. The toasts are timed here when the tick was cancelled.
 */
@Mixin(Tutorial.class)
public class TutorialMixin1201 {
    @Shadow @Final private List<?> timedToasts;
    @Unique private boolean lads$timed;

    @Inject(method = "tick", at = @At(value = "INVOKE", target = "Ljava/util/List;removeIf(Ljava/util/function/Predicate;)Z"))
    private void lads$timed(CallbackInfo ci) {
        lads$timed = true;
    }

    @WrapMethod(method = "tick")
    private void lads$timeToasts(Operation<Void> original) {
        lads$timed = false;
        original.call();
        if (!lads$timed && !timedToasts.isEmpty()) timedToasts.removeIf(toast -> ((TimedToastAccessor1201) toast).lads$updateProgress());
    }
}
