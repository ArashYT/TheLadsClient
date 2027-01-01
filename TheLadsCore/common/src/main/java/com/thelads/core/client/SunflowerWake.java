package com.thelads.core.client;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** The pure half of Sunflower MC's wake-up: what the sleeping server's stub answers and what it is sent. */
public final class SunflowerWake {
    public static final int DEFAULT_BOOT_SECONDS = 100;
    private static final String ASLEEP = "Asleep";

    private SunflowerWake() {}

    /** The stub's status ping answers with the version name "Asleep <bootSeconds>". */
    public static boolean asleep(String version) {
        return version != null && version.startsWith(ASLEEP);
    }

    public static int bootSeconds(String version) {
        if (!asleep(version)) return DEFAULT_BOOT_SECONDS;
        try {
            int seconds = Integer.parseInt(version.substring(ASLEEP.length()).trim());
            return seconds > 0 ? seconds : DEFAULT_BOOT_SECONDS;
        } catch (NumberFormatException e) {
            return DEFAULT_BOOT_SECONDS;
        }
    }

    /** Handshake (next state: login), length-prefixed and uncompressed. */
    public static byte[] handshake(int protocol, String host, int port) {
        return packet(out -> {
            varInt(out, protocol);
            string(out, host);
            out.writeShort(port);
            varInt(out, 2);
        });
    }

    /** Login Start, length-prefixed and uncompressed. */
    public static byte[] loginStart(String name, UUID id) {
        return packet(out -> {
            string(out, name);
            out.writeLong(id.getMostSignificantBits());
            out.writeLong(id.getLeastSignificantBits());
        });
    }

    /** How full the bar is: eases to 90% at the expected time, then creeps; only the server's answer fills it. */
    public static double progress(double elapsedSeconds, int expectedSeconds) {
        double t = Math.max(0, elapsedSeconds) / Math.max(1, expectedSeconds);
        return t < 1 ? 0.9 * t * (1.5 - 0.5 * t) : 0.9 + 0.09 * (1 - Math.exp(1 - t));
    }

    public static String clock(long seconds) {
        return String.format("%d:%02d", seconds / 60, seconds % 60);
    }

    private interface Body {
        void write(DataOutputStream out) throws IOException;
    }

    /** Packet id 0x00 (both packets) and the body, behind its length. */
    private static byte[] packet(Body body) {
        try {
            ByteArrayOutputStream data = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(data);
            varInt(out, 0x00);
            body.write(out);
            ByteArrayOutputStream framed = new ByteArrayOutputStream();
            varInt(new DataOutputStream(framed), data.size());
            data.writeTo(framed);
            return framed.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e); // in memory: can't happen
        }
    }

    private static void varInt(DataOutputStream out, int value) throws IOException {
        while ((value & ~0x7F) != 0) {
            out.writeByte(value & 0x7F | 0x80);
            value >>>= 7;
        }
        out.writeByte(value);
    }

    private static void string(DataOutputStream out, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        varInt(out, bytes.length);
        out.write(bytes);
    }
}
