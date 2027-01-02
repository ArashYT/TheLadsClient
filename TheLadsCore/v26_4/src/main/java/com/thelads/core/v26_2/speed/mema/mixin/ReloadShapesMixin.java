package com.thelads.core.v26_2.speed.mema.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.mema.SharedShapes;
import net.minecraft.server.packs.resources.ReloadInstance;
import net.minecraft.server.packs.resources.SimpleReloadInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Tells {@link SharedShapes} when loading ends. */
@SpeedMixin(feature = "mem.shapes", rivals = {"ferritecore"})
@Mixin(SimpleReloadInstance.class)
abstract class ReloadShapesMixin {
    @Inject(method = "create", at = @At("RETURN"))
    private static void lads$speed$mema$reloadShapes(CallbackInfoReturnable<ReloadInstance> cir) {
        SharedShapes.reloading(cir.getReturnValue());
    }
}
