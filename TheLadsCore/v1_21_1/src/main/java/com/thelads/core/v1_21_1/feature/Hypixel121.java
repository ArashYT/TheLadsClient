package com.thelads.core.v1_21_1.feature;

import com.thelads.core.client.bridge.LadsGameBridge;
import com.thelads.core.client.gui.LadsSettingsScreen;
import com.thelads.core.client.hypixel.HypixelMods;
import com.thelads.core.client.hypixel.HypixelQa;
import com.thelads.core.client.hypixel.RealPing;
import com.thelads.core.config.ModuleSupport;
import com.thelads.core.v1_21_1.gui.LadsSettingsScreen121;
import com.thelads.core.v1_21_1.hud.Mods121;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The Hypixel modules and the real ping (common HypixelMods, RealPing) on 1.21.1, plain Fabric and Zero SMP: server chat through
 * Fabric's game-message event (Chat Cleanup cancels it), a client tick, and the Mod API ping on the hypixel:ping channel (its
 * receiver runs on the network thread, so the arrival time is the reply's). With the official Hypixel Mod API mod installed the
 * channel is its own: the ping then uses status pings. The channel is announced (minecraft:register) only on the connection about
 * to send the first ping, and RealPing pings Hypixel hosts only: no other server sees it.
 */
public final class Hypixel121 {
    private static final Logger LOGGER = LoggerFactory.getLogger("TheLadsCore");
    private static final ResourceLocation CHANNEL = ResourceLocation.parse(RealPing.CHANNEL);
    private static boolean channel;
    private static final CustomPacketPayload.Type<PingPayload> TYPE = new CustomPacketPayload.Type<>(CHANNEL);

    record PingPayload(byte[] data, long nanos) implements CustomPacketPayload {
        static final StreamCodec<FriendlyByteBuf, PingPayload> CODEC = StreamCodec.of((buf, payload) -> buf.writeBytes(payload.data()), buf -> {
            byte[] data = new byte[buf.readableBytes()];
            buf.readBytes(data);
            return new PingPayload(data, System.nanoTime());
        });
        @Override public Type<PingPayload> type() { return TYPE; }
    }

    private Hypixel121() {}

    public static void register() {
        // Quickplay: QuickplayScreen and its key (NativeFeatures), as 1.8.9 Hypixel189.
        ModuleSupport.registerBuiltIn(HypixelMods.HYPIXEL_MODS, "Session Stats", "Bed Wars Height Limit", com.thelads.core.client.hypixel.quickplay.QuickplayModule.NAME, com.thelads.core.modules.NickDetectorModule.NAME);
        ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> overlay || !HypixelMods.chat(message.getString(), System.nanoTime()));
        ClientReceiveMessageEvents.MODIFY_GAME.register((message, overlay) -> {
            if (!overlay && HypixelMods.isStreamerMode()) {
                String raw = message.getString();
                String masked = HypixelMods.filterIncomingChat(raw);
                if (!masked.equals(raw)) return net.minecraft.network.chat.Component.literal(masked);
            }
            return message;
        });
        ClientSendMessageEvents.ALLOW_COMMAND.register(command -> !HypixelMods.handleOutgoingCommand(command));
        ClientSendMessageEvents.MODIFY_CHAT.register(HypixelMods::handleOutgoingChat);
        ClientSendMessageEvents.MODIFY_COMMAND.register(HypixelMods::handleOutgoingChat);
        ClientTickEvents.END_CLIENT_TICK.register(client -> HypixelMods.tick(LadsGameBridge.get(), client.level, client.getConnection(), System.nanoTime()));
        net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            if (world.isClientSide() && com.thelads.core.client.hypixel.OpenedChestHighlight.isEnabled() && hitResult != null) {
                net.minecraft.core.BlockPos pos = hitResult.getBlockPos();
                if (pos != null) {
                    com.thelads.core.client.hypixel.OpenedChestHighlight.onChestOpened(pos.getX(), pos.getY(), pos.getZ());
                }
            }
            return net.minecraft.world.InteractionResult.PASS;
        });
        if (Mods121.loaded("hypixel_mod_api")) return;
        try {
            PayloadTypeRegistry.playS2C().register(TYPE, PingPayload.CODEC);
            PayloadTypeRegistry.playC2S().register(TYPE, PingPayload.CODEC);
            channel = true;
        } catch (RuntimeException taken) {
            LOGGER.info("Lads real ping: {} is registered by another mod, using status pings", RealPing.CHANNEL);
        }
        if (!Boolean.getBoolean("thelads.verifyAutoWorld") && System.getProperty("thelads.qaScript") == null) return;
        // QA only: the integrated server answers like Hypixel ("pong"), so the QA world exercises the whole round trip; and the script
        // verb "hypixel" runs the common Hypixel routine (HypixelQa, screenshots/hypixel-*.png). Plain Fabric and Zero SMP.
        // The answer waits 37 ms, so the measured round trip is told apart from the listed 0 ms of singleplayer.
        if (channel) ServerPlayNetworking.registerGlobalReceiver(TYPE, (payload, context) ->
            CompletableFuture.delayedExecutor(37, TimeUnit.MILLISECONDS).execute(() ->
                ServerPlayNetworking.send(context.player(), new PingPayload(new byte[] {1, 1, 4, 'p', 'o', 'n', 'g'}, 0))));
        QaProbe121.registerStep("channels", args -> { String when = args.length > 1 ? args[1] : "script"; QuietChannelsQa121.sample(when, when.contains("after")); return true; });
        QaProbe121.registerStep("hypixel", args -> {
            if (qa == null) qa = new HypixelQa();
            try {
                if (!qa.tick(QA)) return false;
            } catch (Exception failure) {
                throw new IllegalStateException(failure);
            }
            if (!qa.failures().isEmpty()) throw new IllegalStateException("hypixel QA: " + qa.failures());
            return true;
        });
    }

    private static HypixelQa qa;
    private static final HypixelQa.Game QA = new HypixelQa.Game() {
        @Override public void command(String command) { Minecraft.getInstance().player.connection.sendCommand(command); }
        @Override public boolean serverAnswersPings() { return channel; }
        @Override public void pong(byte[] payload) { RealPing.receive(RealPing.CHANNEL, payload, System.nanoTime()); }
        @Override public void holdTab(boolean down) { Minecraft.getInstance().options.keyPlayerList.setDown(down); }
        @Override public void openChat() { Minecraft.getInstance().setScreen(new ChatScreen("")); }
        @Override public LadsSettingsScreen openSettings(String module) {
            LadsSettingsScreen121 menu = new LadsSettingsScreen121(null);
            Minecraft.getInstance().setScreen(menu);
            if (module != null) menu.openModule(module);
            return menu.ui();
        }
        @Override public void closeScreen() { Minecraft.getInstance().setScreen(null); }
        @Override public void channels(String when) { QuietChannelsQa121.sample(when, when.contains("after the ping")); }
        @Override public void screenshot(String name) throws Exception { QaProbe121.shot(Minecraft.getInstance(), name); }
    };

    /** RealPing's Mod API request (the bridge's sendPluginMessage). */
    public static boolean send(String name, byte[] data) {
        if (!channel || !RealPing.CHANNEL.equals(name) || Minecraft.getInstance().getConnection() == null) return false;
        try {
            if (ClientPlayNetworking.getGlobalReceivers().contains(CHANNEL)) return false; // another mod's since startup: status pings
            // This connection's receiver, registered (and announced) just before its first ping; gone with the connection.
            if (!ClientPlayNetworking.getReceived().contains(CHANNEL))
                ClientPlayNetworking.registerReceiver(TYPE, (payload, context) -> RealPing.receive(RealPing.CHANNEL, payload.data(), payload.nanos()));
            ClientPlayNetworking.send(new PingPayload(data, 0));
            return true;
        } catch (RuntimeException failure) {
            LOGGER.debug("Lads real ping: could not send {}: {}", name, failure.toString());
            return false;
        }
    }
}
