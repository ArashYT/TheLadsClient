package com.thelads.core.v1_21_11.mixin;

import com.thelads.core.client.HypixelSafetyManager;
import com.thelads.core.client.social.SocialState;
import com.thelads.core.v1_21_11.feature.NativeReconnect;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.TransferState;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Every server join (server list, direct connect, quick play, transfers) starts here: AutoReconnect remembers it. */
@Mixin(ConnectScreen.class)
abstract class ReconnectTargetMixin {
    @Inject(method = "startConnecting", at = @At("HEAD"), require = 1, cancellable = true)
    private static void lads$rememberServer(Screen parent, Minecraft minecraft, ServerAddress address, ServerData server, boolean quickPlay,
                                            TransferState transfer, CallbackInfo ci) {
        // Anti-ban: a game that runs a friend's mods (ModSync) never logs in where those mods could get the player banned
        if (SocialState.get().refusesJoin(address.getHost())) {
            minecraft.setScreen(parent);
            ci.cancel();
            return;
        }
        NativeReconnect.connecting(address, server, transfer);
    }

    /**
     * Anti-ban: vanilla keeps the pre-transfer {@code ServerData.ip} across transfer packets. Track the real transfer
     * target right before {@code connect(...)} launches the connector thread (and after {@code disconnectWithProgressScreen}).
     */
    @Inject(
        method = "startConnecting",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/ConnectScreen;connect(Lnet/minecraft/client/Minecraft;Lnet/minecraft/client/multiplayer/resolver/ServerAddress;Lnet/minecraft/client/multiplayer/ServerData;Lnet/minecraft/client/multiplayer/TransferState;)V"
        ),
        require = 1
    )
    private static void lads$trackTransferTarget(Screen parent, Minecraft minecraft, ServerAddress address, ServerData server, boolean quickPlay,
                                                 TransferState transfer, CallbackInfo ci) {
        if (transfer != null) {
            HypixelSafetyManager.setTransferTarget(address != null ? address.getHost() : null, address != null ? address.getPort() : 0);
        } else {
            HypixelSafetyManager.clearTransferTarget();
        }
    }
}
