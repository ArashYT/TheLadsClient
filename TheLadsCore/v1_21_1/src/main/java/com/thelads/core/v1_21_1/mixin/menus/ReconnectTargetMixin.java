package com.thelads.core.v1_21_1.mixin.menus;

import com.thelads.core.client.HypixelSafetyManager;
import com.thelads.core.client.social.SocialState;
import com.thelads.core.v1_21_1.feature.NativeReconnect121;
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

/** Every server join (server list, direct connect, quick play) starts here: AutoReconnect remembers it. */
@Mixin(ConnectScreen.class)
abstract class ReconnectTargetMixin {
    @Inject(method = "startConnecting", at = @At("HEAD"), require = 1, cancellable = true)
    private static void lads$rememberServer(Screen parent, Minecraft minecraft, ServerAddress address, ServerData server,
                                            boolean quickPlay, TransferState transfer, CallbackInfo ci) {
        // Anti-ban: a game that runs a friend's mods (ModSync) never logs in where those mods could get the player banned
        if (SocialState.get().refusesJoin(address.getHost())) {
            minecraft.setScreen(parent);
            ci.cancel();
            return;
        }
        // Anti-ban: after a server transfer the rules of the server actually joined apply, not of the list entry
        if (transfer != null) HypixelSafetyManager.setTransferTarget(address != null ? address.getHost() : null, address != null ? address.getPort() : 0);
        else HypixelSafetyManager.clearTransferTarget();
        NativeReconnect121.connecting(address, server);
    }
}
