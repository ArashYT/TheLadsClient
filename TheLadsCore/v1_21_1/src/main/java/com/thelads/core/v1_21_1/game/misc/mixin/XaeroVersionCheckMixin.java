package com.thelads.core.v1_21_1.game.misc.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Xaero's Minimap and World Map look online for a newer version of themselves at every start and, when there is one, open a
 * "These mods are out-of-date" screen over the first menu. The launcher keeps both up to date, so the check never runs (as on 1.8.9);
 * the mods then take "not outdated". Absent from a game without them: require 0.
 */
@Pseudo
@Mixin(targets = {"xaero.common.misc.Internet", "xaero.map.misc.Internet"}, remap = false)
public abstract class XaeroVersionCheckMixin {
    @Inject(method = "checkModVersion", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void lads$noVersionCheck(CallbackInfo callback) {
        callback.cancel();
    }
}
