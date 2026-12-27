package com.thelads.core.v1_21_1.packcompat.mixin;

import net.minecraft.server.MinecraftServer;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// FinalBreath's SERVER_STOPPING hook calls FinalBreathState.get(server).setDirty(), which calls
// server.overworld().getDataStorage(). Flashback's ReplayServer has no overworld during stopServer(),
// throwing an NPE that aborts stopServer() before SERVER_STOPPED fires. Return a dummy state for
// ReplayServer or any server with a null overworld.
@Pseudo
@Mixin(targets = "dev.abrahamimstall.finalbreath.persistence.FinalBreathState", remap = false)
public abstract class FinalBreathFlashbackMixin {
    @Unique private static volatile Object lads$dummyState;
    @Unique private static boolean lads$logged;

    @Inject(method = "get", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void lads$guardReplayServer(MinecraftServer server, CallbackInfoReturnable<Object> cir) {
        if (server == null) {
            return;
        }
        if (server.overworld() == null
                || "com.moulberry.flashback.playback.ReplayServer".equals(server.getClass().getName())) {
            Object dummy = lads$dummyState;
            if (dummy == null) {
                try {
                    Class<?> stateClass = Class.forName(
                            "dev.abrahamimstall.finalbreath.persistence.FinalBreathState",
                            false,
                            server.getClass().getClassLoader()
                    );
                    dummy = stateClass.getDeclaredConstructor().newInstance();
                    lads$dummyState = dummy;
                } catch (Throwable t) {
                    LoggerFactory.getLogger("TheLadsCore")
                            .warn("[Lads] failed to create dummy FinalBreathState for ReplayServer", t);
                    return;
                }
            }
            cir.setReturnValue(dummy);
            if (!lads$logged) {
                lads$logged = true;
                LoggerFactory.getLogger("TheLadsCore")
                        .info("[Lads] returned dummy FinalBreathState for Flashback ReplayServer");
            }
        }
    }
}
