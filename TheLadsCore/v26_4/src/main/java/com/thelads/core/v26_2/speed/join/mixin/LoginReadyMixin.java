package com.thelads.core.v26_2.speed.join.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.join.QuickLogin;
import net.minecraft.network.Connection;
import net.minecraft.network.TickablePacketListener;
import net.minecraft.server.network.ServerLoginPacketListenerImpl;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@SpeedMixin(feature = "join.quickLogin")
@Mixin(ServerLoginPacketListenerImpl.class)
abstract class LoginReadyMixin {
    @Shadow @Final private Connection connection;

    @Inject(method = "startOfflineClientVerification", at = @At("RETURN"))
    private void lads$speed$join$loginReady(CallbackInfo ci) {
        QuickLogin.loginReady(connection, (TickablePacketListener) this);
    }
}
