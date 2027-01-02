package com.thelads.core.v26_2.speed.mema.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.mema.SharedNames;
import net.minecraft.server.packs.resources.ReloadInstance;
import net.minecraft.server.packs.resources.SimpleReloadInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Tells {@link SharedNames} when loading ends. */
@SpeedMixin(feature = "mem.ids", rivals = {"ferritecore", "modernfix"})
@Mixin(SimpleReloadInstance.class)
abstract class ReloadNamesMixin {
    @Inject(method = "create", at = @At("RETURN"))
    private static void lads$speed$mema$reloadNames(CallbackInfoReturnable<ReloadInstance> cir) {
        SharedNames.reloading(cir.getReturnValue());
    }
}
