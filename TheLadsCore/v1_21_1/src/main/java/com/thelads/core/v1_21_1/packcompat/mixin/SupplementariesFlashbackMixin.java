package com.thelads.core.v1_21_1.packcompat.mixin;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Supplementaries' FaucetBehaviorsManager.apply calls onLevelLoad(currentServer.overworld()) without
// checking for null. When Flashback opens a ReplayServer (whose overworld may be null or dummy),
// FakeServerLevel.<init>(null) throws an NPE and crashes replay loading. Skip onLevelLoad when the
// level is null or belongs to Flashback's ReplayServer.
@Pseudo
@Mixin(targets = "net.mehvahdjukaar.supplementaries.common.block.faucet.FaucetBehaviorsManager", remap = false)
public abstract class SupplementariesFlashbackMixin {
    @Unique private static boolean lads$logged;

    @Inject(method = "onLevelLoad", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void lads$skipForReplayServer(ServerLevel level, CallbackInfo ci) {
        if (level == null) {
            ci.cancel();
            if (!lads$logged) {
                lads$logged = true;
                LoggerFactory.getLogger("TheLadsCore")
                        .info("[Lads] skipped Supplementaries FaucetBehaviorsManager.onLevelLoad for null level");
            }
            return;
        }
        MinecraftServer server = level.getServer();
        if (server == null || "com.moulberry.flashback.playback.ReplayServer".equals(server.getClass().getName())) {
            ci.cancel();
            if (!lads$logged) {
                lads$logged = true;
                LoggerFactory.getLogger("TheLadsCore")
                        .info("[Lads] skipped Supplementaries FaucetBehaviorsManager.onLevelLoad for Flashback ReplayServer");
            }
        }
    }
}
