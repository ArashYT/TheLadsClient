package com.thelads.core.v1_21_1.perf.mixin;

import com.thelads.core.v1_21_1.perf.FuelCache121;
import net.fabricmc.fabric.impl.content.registry.FuelRegistryImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A fuel added or removed late clears the cached map. */
@Mixin(value = FuelRegistryImpl.class, remap = false)
public abstract class FuelRegistryMixin121 {
    @Inject(method = {"add*", "remove*", "clear*"}, at = @At("HEAD"))
    private void lads$fuelsChanged(CallbackInfo ci) {
        FuelCache121.map = null;
    }
}
