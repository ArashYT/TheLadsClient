package com.thelads.core.v1_20_1.game.misc.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Euphoria Patches asks Modrinth for a newer version of itself on every launch, and its own start waits for the answer: a slow
 * answer held the game back for 10 seconds (its timeout, 30 at most). The launcher keeps the mod up to date, so the check never
 * starts; the mod then takes "no newer version" without waiting. Absent from a game without the mod: require 0.
 */
@Pseudo
@Mixin(targets = "com.euphoriapatches.euphoria_patcher.util.UpdateChecker", remap = false)
public abstract class EuphoriaUpdateCheckMixin {
    @Inject(method = "checkForUpdates()V", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void lads$noUpdateCheck(CallbackInfo callback) {
        callback.cancel();
    }
}
