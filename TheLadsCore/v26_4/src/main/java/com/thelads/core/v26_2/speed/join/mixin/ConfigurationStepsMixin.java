package com.thelads.core.v26_2.speed.join.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.join.QuickLogin;
import net.minecraft.network.Connection;
import net.minecraft.network.TickablePacketListener;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@SpeedMixin(feature = "join.quickLogin")
@Mixin(ServerConfigurationPacketListenerImpl.class)
abstract class ConfigurationStepsMixin extends ServerCommonPacketListenerImpl {
    private ConfigurationStepsMixin(MinecraftServer server, Connection connection, CommonListenerCookie cookie) {
        super(server, connection, cookie);
    }

    @Inject(method = "startConfiguration", at = @At("RETURN"))
    private void lads$speed$join$configuring(CallbackInfo ci) {
        QuickLogin.configuring(connection, (TickablePacketListener) this);
    }

    @Inject(method = "handleConfigurationFinished", at = @At("RETURN"))
    private void lads$speed$join$configured(CallbackInfo ci) {
        if (connection.isMemoryConnection()) QuickLogin.done();
    }
}
