package com.thelads.core.v1_21_1.game.misc.mixin;

import com.thelads.core.client.EuphoriaNotice;
import net.fabricmc.loader.api.FabricLoader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** No Euphoria Patches box over the title screen for a player without a Complementary pack: {@link EuphoriaNotice}. */
@Pseudo
@Mixin(targets = "com.euphoriapatches.euphoria_patcher.integration.sodium.SodiumConsole", remap = false)
public abstract class EuphoriaNoticeMixin {
    @Inject(method = "logMessage(IILjava/lang/String;)V", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void lads$onlyWithComplementary(int level, int duration, String message, CallbackInfo callback) {
        if (!EuphoriaNotice.wanted(FabricLoader.getInstance().getGameDir().resolve("shaderpacks"))) {
            callback.cancel();
        }
    }
}
