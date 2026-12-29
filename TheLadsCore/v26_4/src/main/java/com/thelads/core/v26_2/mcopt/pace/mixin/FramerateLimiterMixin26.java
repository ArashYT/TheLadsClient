package com.thelads.core.v26_2.mcopt.pace.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thelads.core.v26_2.mcopt.pace.FrameCap;
import com.thelads.core.v26_2.mcopt.reflex.Reflex;
import com.thelads.core.v26_2.mcopt.reflex.ReflexMixinPlugin;
import net.minecraft.client.FramerateLimiter;
import org.spongepowered.asm.mixin.Mixin;

/** Wraps the whole method, the framepacer mod's cancelling HEAD inject included, so neither its wait nor vanilla's runs. */
@Mixin(FramerateLimiter.class)
public class FramerateLimiterMixin26 {
    @WrapMethod(method = "limitDisplayFPS")
    private static void lads$oneFrameCap(int framerateLimit, Operation<Void> original) {
        if (ReflexMixinPlugin.ANY && Reflex.takeCap(framerateLimit)) return;
        if (FrameCap.ON) FrameCap.limit(framerateLimit);
        else original.call(framerateLimit);
    }
}
