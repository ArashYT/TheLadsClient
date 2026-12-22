package com.thelads.core.v1_21_1.feature;

import com.thelads.core.client.HypixelSafetyManager;
import com.thelads.core.client.worldedit.WorldEditCUI;
import com.thelads.core.v1_21_1.net.LadsPayloads;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

/**
 * WorldEdit CUI networking for 1.21.1.
 * Announces the channel per-connection and sends the v|4 handshake only when enabled
 * and not disallowed on Hypixel, matching the Hypixel121 per-connection model.
 */
public final class WorldEditCui121 {
    private static boolean typed, registered;

    private WorldEditCui121() {}

    public static void onJoin() {
        WorldEditCUI.clear();
        if (!WorldEditCUI.on || HypixelSafetyManager.isDisallowed(WorldEditCUI.NAME) || !register()) return;
        try {
            // Announces the channel on this connection only; the packet listener mixin takes the payload before this handler.
            if (!ClientPlayNetworking.getReceived().contains(LadsPayloads.Cui.TYPE.id()))
                ClientPlayNetworking.registerReceiver(LadsPayloads.Cui.TYPE, (payload, context) -> {});
            ClientPlayNetworking.send(new LadsPayloads.Cui(WorldEditCUI.getHandshakePayload()));
        } catch (RuntimeException ignored) {}
    }

    /** The codec, once; false while another mod owns worldedit:cui. */
    public static boolean register() {
        if (typed) return registered;
        typed = true;
        try {
            PayloadTypeRegistry.playS2C().register(LadsPayloads.Cui.TYPE, LadsPayloads.Cui.CODEC);
            PayloadTypeRegistry.playC2S().register(LadsPayloads.Cui.TYPE, LadsPayloads.Cui.CODEC);
            registered = true;
        } catch (RuntimeException taken) {
            registered = false;
        }
        return registered;
    }
}
