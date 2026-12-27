package com.thelads.core.v1_21_1.packcompat.mixin;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Flashback's ReplayServer switches the viewer through CONFIGURATION using a custom hook that
// bypasses Fabric Networking's channel negotiation (minecraft:register). When the viewer re-enters
// PLAY, server-side Cardinal Components sees ServerPlayNetworking.canSend == false and disconnects
// the viewer ("This server requires Cardinal Components API"). Skip server-side CCA sync on
// Flashback's ReplayServer; recorded CCA payloads still reach the client through Flashback.
@Pseudo
@Mixin(targets = "org.ladysnake.cca.api.v3.component.ComponentKey", remap = false)
public abstract class CardinalComponentsFlashbackMixin {
    @Unique private static boolean lads$logged;

    @Inject(
            method = {
                    "syncWith(Lnet/minecraft/class_3222;Lorg/ladysnake/cca/api/v3/component/ComponentProvider;Lorg/ladysnake/cca/api/v3/component/sync/ComponentPacketWriter;Lorg/ladysnake/cca/api/v3/component/sync/PlayerSyncPredicate;)V",
                    "syncWith(Lnet/minecraft/server/level/ServerPlayer;Lorg/ladysnake/cca/api/v3/component/ComponentProvider;Lorg/ladysnake/cca/api/v3/component/sync/ComponentPacketWriter;Lorg/ladysnake/cca/api/v3/component/sync/PlayerSyncPredicate;)V"
            },
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0
    )
    private void lads$skipSyncForReplayServer(
            ServerPlayer player,
            @Coerce Object provider,
            @Coerce Object writer,
            @Coerce Object predicate,
            CallbackInfo ci
    ) {
        if (player == null) {
            return;
        }
        MinecraftServer server = player.getServer();
        if (server != null && "com.moulberry.flashback.playback.ReplayServer".equals(server.getClass().getName())) {
            ci.cancel();
            if (!lads$logged) {
                lads$logged = true;
                LoggerFactory.getLogger("TheLadsCore")
                        .info("[Lads] skipped server-side Cardinal Components syncWith for Flashback ReplayServer");
            }
        }
    }
}
