package com.thelads.core.v1_21_1.net;

import com.thelads.core.client.AppleSkinSync;
import com.thelads.core.client.ladsapi.LadsApi;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** The raw-byte custom payloads (no length prefix) that 1.20.1 sends as plain buffers. Registering a codec announces nothing. */
public final class LadsPayloads {
    private LadsPayloads() {}

    public record Api(byte[] data) implements CustomPacketPayload {
        public static final Type<Api> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(LadsApi.NAMESPACE, LadsApi.PATH));
        public static final StreamCodec<FriendlyByteBuf, Api> CODEC = codec(LadsApi.MAX_IN, Api::new, Api::data);
        @Override public Type<Api> type() { return TYPE; }
    }

    public record Cui(byte[] data) implements CustomPacketPayload {
        public static final Type<Cui> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("worldedit", "cui"));
        public static final StreamCodec<FriendlyByteBuf, Cui> CODEC = codec(32767, Cui::new, Cui::data);
        @Override public Type<Cui> type() { return TYPE; }
    }

    /** AppleSkin's three server values: one record class, one payload type per channel. */
    public record AppleSkin(Type<AppleSkin> type, byte[] data) implements CustomPacketPayload {}

    public static void registerAppleSkin() {
        for (String channel : new String[] {AppleSkinSync.SATURATION, AppleSkinSync.EXHAUSTION, AppleSkinSync.NATURAL_REGENERATION}) {
            CustomPacketPayload.Type<AppleSkin> type = new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(AppleSkinSync.NAMESPACE, channel));
            PayloadTypeRegistry.playS2C().register(type, codec(64, bytes -> new AppleSkin(type, bytes), AppleSkin::data));
        }
    }

    private static <T> StreamCodec<FriendlyByteBuf, T> codec(int max, java.util.function.Function<byte[], T> read, java.util.function.Function<T, byte[]> data) {
        return StreamCodec.of((buf, payload) -> buf.writeBytes(data.apply(payload)), buf -> {
            int readable = buf.readableBytes();
            if (readable > max) {
                buf.skipBytes(readable);
                return read.apply(new byte[0]);
            }
            byte[] bytes = new byte[readable];
            buf.readBytes(bytes);
            return read.apply(bytes);
        });
    }
}
