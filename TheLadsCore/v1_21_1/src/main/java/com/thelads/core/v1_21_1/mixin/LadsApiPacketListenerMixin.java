package com.thelads.core.v1_21_1.mixin;

import com.thelads.core.client.ladsapi.LadsApiClient;
import com.thelads.core.client.worldedit.WorldEditCUI;
import com.thelads.core.v1_21_1.feature.WorldEditCui121;
import com.thelads.core.v1_21_1.net.LadsApiTransport121;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import com.thelads.core.v1_21_1.net.LadsPayloads;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mixin into ClientPacketListener for LadsClientAPI custom payload interception and connection lifecycle.
 *
 * Priority 500 ensures this runs before Fabric API's ClientPlayNetworkHandlerMixin (priority 999).
 * When a lads:api packet arrives, the payload is copied and handed to LadsApiClient on the game thread,
 * and the handler is cancelled so Fabric API and vanilla never see or release it.
 */
@Mixin(value = ClientPacketListener.class, priority = 500)
public abstract class LadsApiPacketListenerMixin {

    static {
        LadsApiTransport121.init();
    }

    @Inject(method = "handleCustomPayload", at = @At("HEAD"), cancellable = true, require = 1)
    private void lads$handleCustomPayload(CustomPacketPayload payload, CallbackInfo ci) {
        if (payload instanceof LadsPayloads.Cui cui) {
            if (WorldEditCUI.on && !com.thelads.core.client.HypixelSafetyManager.isDisallowed(WorldEditCUI.NAME)) {
                Minecraft mc = Minecraft.getInstance();
                if (mc.isSameThread()) WorldEditCUI.onPacket("worldedit:cui", cui.data());
                else mc.execute(() -> WorldEditCUI.onPacket("worldedit:cui", cui.data()));
                ci.cancel();
            }
        } else if (payload instanceof LadsPayloads.Api api) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.isSameThread()) LadsApiClient.receive(api.data());
            else mc.execute(() -> LadsApiClient.receive(api.data()));
            ci.cancel();
        }
    }

    @Inject(method = "handleConfigurationStart", at = @At("HEAD"), require = 1)
    private void lads$handleConfigurationStart(net.minecraft.network.protocol.game.ClientboundStartConfigurationPacket packet, CallbackInfo ci) {
        LadsApiClient.serverSwitch();
    }

    @Inject(method = "handleLogin", at = @At("TAIL"), require = 1)
    private void lads$handleLogin(ClientboundLoginPacket packet, CallbackInfo ci) {
        LadsApiClient.joinGame(packet.commonPlayerSpawnInfo().seed());
        LadsApiClient.dimension(packet.commonPlayerSpawnInfo().dimension().hashCode());
        WorldEditCui121.onJoin();
    }

    @Inject(method = "handleRespawn", at = @At("TAIL"), require = 1)
    private void lads$handleRespawn(ClientboundRespawnPacket packet, CallbackInfo ci) {
        LadsApiClient.respawn(packet.commonPlayerSpawnInfo().seed());
        LadsApiClient.dimension(packet.commonPlayerSpawnInfo().dimension().hashCode());
        WorldEditCUI.clear();
    }

    @Inject(method = "onDisconnect", at = @At("HEAD"), require = 1)
    private void lads$onDisconnect(net.minecraft.network.DisconnectionDetails details, CallbackInfo ci) {
        LadsApiClient.reset();
        WorldEditCUI.clear();
    }

    // Leaving through the pause menu (level.disconnect + Minecraft.clearLevel) never reaches onDisconnect on 1.21.1: the closed
    // connection is no longer ticked. clearLevel always calls close(), so the server's rules go here (1.9.19 QA, CHK-06).
    @Inject(method = "close", at = @At("HEAD"), require = 1)
    private void lads$onClose(CallbackInfo ci) {
        LadsApiClient.reset();
        WorldEditCUI.clear();
        com.thelads.core.v1_21_1.compat.FabricPlaySession121.end((ClientPacketListener) (Object) this);
    }
}
