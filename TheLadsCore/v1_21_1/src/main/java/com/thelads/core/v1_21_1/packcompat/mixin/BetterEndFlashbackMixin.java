package com.thelads.core.v1_21_1.packcompat.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.dimension.LevelStem;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// BetterEnd calls TerrainGenerator.initNoise on every ServerLevel in Level.END and throws
// "Biome source config is not set" when the biome source has no WoverEndConfig. Flashback's
// ReplayServer creates dummy levels without WorldWeaver biome sources, crashing replay playback
// as soon as a replay opens. Skip BetterEnd's noise init on Flashback's ReplayServer.
@Pseudo
@Mixin(targets = "org.betterx.betterend.world.generator.TerrainGenerator", remap = false)
public abstract class BetterEndFlashbackMixin {
    @Unique private static boolean lads$logged;

    @Inject(method = "onServerLevelInit", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void lads$skipForReplayServer(ServerLevel level, LevelStem stem, long seed, CallbackInfo ci) {
        if (level == null || level.getServer() == null) {
            return;
        }
        if ("com.moulberry.flashback.playback.ReplayServer".equals(level.getServer().getClass().getName())) {
            ci.cancel();
            if (!lads$logged) {
                lads$logged = true;
                LoggerFactory.getLogger("TheLadsCore")
                        .info("[Lads] skipped BetterEnd TerrainGenerator.onServerLevelInit for Flashback ReplayServer");
            }
        }
    }
}
