package com.thelads.core.v26_2.speed.memb.mixin;

import com.mojang.datafixers.DSL;
import com.mojang.datafixers.types.Type;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.memb.LazyFixers;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Registering mobs and block entities looks every name up in the converters, only to log a missing one. */
@SpeedMixin(feature = "mem.fixers", rivals = {"lazydfu", "modernfix", "smoothboot", "datafixerslayer", "dfuoptimizer"})
@Mixin(Util.class)
public abstract class FixerNamesMixin {
    @Inject(method = "fetchChoiceType", at = @At("HEAD"), cancellable = true)
    private static void lads$speed$memb$skipNameCheck(DSL.TypeReference reference, String name, CallbackInfoReturnable<Type<?>> cir) {
        if (LazyFixers.deferred() && !LazyFixers.built()) cir.setReturnValue(null);
    }
}
