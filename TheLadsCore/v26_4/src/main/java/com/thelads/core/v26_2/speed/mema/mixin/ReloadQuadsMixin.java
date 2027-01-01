package com.thelads.core.v26_2.speed.mema.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.mema.SharedQuads;
import net.minecraft.server.packs.resources.ReloadInstance;
import net.minecraft.server.packs.resources.SimpleReloadInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Tells {@link SharedQuads} when models load. */
@SpeedMixin(feature = "mem.models", rivals = {"ferritecore", "modernfix"})
@Mixin(SimpleReloadInstance.class)
abstract class ReloadQuadsMixin {
    @Inject(method = "create", at = @At("RETURN"))
    private static void lads$speed$mema$reloadQuads(CallbackInfoReturnable<ReloadInstance> cir) {
        SharedQuads.reloading(cir.getReturnValue());
    }
}
