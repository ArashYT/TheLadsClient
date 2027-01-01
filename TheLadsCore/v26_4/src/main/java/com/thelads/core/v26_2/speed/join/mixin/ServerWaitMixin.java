package com.thelads.core.v26_2.speed.join.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.join.QuickLogin;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** The server's nap before its next tick; naps inside a tick are left alone. */
@SpeedMixin(feature = "join.quickLogin")
@Mixin(MinecraftServer.class)
abstract class ServerWaitMixin {
    @Shadow private boolean waitingForNextTick;

    @WrapMethod(method = "waitForTasks")
    private void lads$speed$join$waitForTasks(Operation<Void> original) {
        if (!waitingForNextTick || !QuickLogin.waitWithVisitor((MinecraftServer) (Object) this)) original.call();
    }
}
