package com.thelads.core.v26_2.speed.quit.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.quit.QuitGuard;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells the guard which thread is a server: while it lives, its world may still be saving. */
@SpeedMixin(feature = "quit.guard")
@Mixin(MinecraftServer.class)
abstract class ServerThreadQuitGuardMixin {
    @Inject(method = "runServer()V", at = @At("HEAD"))
    private void lads$speed$quit$seeServerThread(CallbackInfo ci) {
        QuitGuard.serverThread(Thread.currentThread());
    }
}
