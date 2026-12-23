package com.thelads.core.v1_21_1.net;

import com.thelads.core.client.ladsapi.LadsApi;
import com.thelads.core.client.ladsapi.LadsApiClient;
import java.util.concurrent.atomic.AtomicBoolean;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * LadsClientAPI transport for Minecraft 1.21.1 (Fabric & Forge via Sinytra Connector).
 *
 * Anti-ban rule:
 * 1. The client NEVER announces lads:api (no Fabric global receiver registration, no FML REGISTER).
 * 2. The client NEVER initiates communication; outgoing packets are sent strictly in response to server payloads
 *    as directed by LadsApiClient.
 * 3. Outgoing payloads use vanilla ServerboundCustomPayloadPacket on the current connection.
 */
public final class LadsApiTransport121 {
    private static final Logger LOGGER = LoggerFactory.getLogger("TheLadsCore");
    public static final ResourceLocation CHANNEL = ResourceLocation.fromNamespaceAndPath(LadsApi.NAMESPACE, LadsApi.PATH);
    private static final AtomicBoolean INITIALIZED = new AtomicBoolean(false);

    private LadsApiTransport121() {}

    /**
     * Installs the 1.21.1 transport into LadsApiClient and hooks disconnect reset.
     * Safe to call multiple times; installation is performed exactly once.
     */
    public static void init() {
        if (!INITIALIZED.compareAndSet(false, true)) {
            return;
        }
        try {
            PayloadTypeRegistry.playS2C().register(LadsPayloads.Api.TYPE, LadsPayloads.Api.CODEC);
            PayloadTypeRegistry.playC2S().register(LadsPayloads.Api.TYPE, LadsPayloads.Api.CODEC);
        } catch (RuntimeException failure) {
            LOGGER.error("LadsApi: could not register the payload type: {}", failure.toString());
        }
        LadsApiClient.install(LadsApiTransport121::send, "1.21.1");
        NativeServerOptions.install(); // ServerOptionMixin answers "Minecraft" option rules (every option and keybind)
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> LadsApiClient.reset());
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.START_CLIENT_TICK.register(client -> com.thelads.core.client.ladsapi.minigame.Minigame.tick());
        LOGGER.debug("LadsApi 1.21.1 transport initialized.");
    }

    /**
     * Sends one lads:api payload via a vanilla ServerboundCustomPayloadPacket on the active connection.
     * Called on the game thread by LadsApiClient.
     */
    public static void send(byte[] payload) {
        if (!isValidPayload(payload)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return;
        }
        ClientPacketListener connection = mc.getConnection();
        if (connection == null) {
            return;
        }
        try {
            connection.send(new ServerboundCustomPayloadPacket(new LadsPayloads.Api(payload)));
        } catch (RuntimeException failure) {
            LOGGER.debug("LadsApi: could not send custom payload: {}", failure.toString());
        }
    }

    /**
     * Validates that an outbound payload is non-null, non-empty, and does not exceed MAX_OUT.
     */
    public static boolean isValidPayload(byte[] payload) {
        return payload != null && payload.length > 0 && payload.length <= LadsApi.MAX_OUT;
    }

    /**
     * Validates that an inbound payload length is non-negative and does not exceed MAX_IN.
     */
    public static boolean isValidInboundLength(int length) {
        return length >= 0 && length <= LadsApi.MAX_IN;
    }

    /**
     * Checks if the given ResourceLocation matches lads:api.
     */
    public static boolean isLadsApiChannel(ResourceLocation id) {
        return id != null && LadsApi.NAMESPACE.equals(id.getNamespace()) && LadsApi.PATH.equals(id.getPath());
    }
}
