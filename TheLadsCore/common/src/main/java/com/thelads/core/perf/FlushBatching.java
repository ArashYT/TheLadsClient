package com.thelads.core.perf;

import com.thelads.core.client.HypixelSafetyManager;
import java.net.InetSocketAddress;
import java.net.SocketAddress;

/**
 * Packet Flush Batching: the client channel gets a flush-consolidation handler, so several writes in one event-loop pass reach the
 * socket in one flush. Order and content of packets stay the same; there is no timer and no per-tick batching.
 * Kill switch: -Dlads.flushBatch=false. Mirrored from the "Packet Flush Batching" option in Performance; read at channel init.
 * Gated through {@link HypixelSafetyManager}: active in singleplayer, LAN, our own servers and known-allowed servers; off on banning
 * and unknown servers unless bypassed per server through the red warning screen.
 */
public final class FlushBatching {
    /** Server-safety gate key in {@link HypixelSafetyManager} (also stored in server_bypasses.json). */
    public static final String GATE = "PacketFlushBatching";
    /** Flushes pending in one event-loop pass before the handler flushes anyway (Netty's FlushConsolidationHandler argument). */
    public static final int EXPLICIT_FLUSH_AFTER = 256;
    private static final boolean PROPERTY_ON = !"false".equalsIgnoreCase(System.getProperty("lads.flushBatch"));
    public static volatile boolean enabled = true;

    private FlushBatching() {}

    /** Resolves the server address at channelActive time, failing closed to "unknown" when neither is available. */
    public static String resolveAddress(String currentServerIp, SocketAddress remoteAddress) {
        String remote = null;
        if (remoteAddress instanceof InetSocketAddress isa) {
            String host = isa.getHostString();
            if (host != null && !host.isBlank()) {
                remote = host + ":" + isa.getPort();
            }
        }
        if (remote != null && HypixelSafetyManager.isP2PProxy(remote)) {
            return remote;
        }
        String transfer = HypixelSafetyManager.getTransferTarget();
        if (transfer != null) {
            String trimmed = transfer.trim();
            return (!trimmed.isEmpty() && !"unknown".equalsIgnoreCase(trimmed)) ? trimmed : "unknown";
        }
        if (currentServerIp != null && !currentServerIp.isBlank() && !"Unknown".equalsIgnoreCase(currentServerIp.trim())) {
            return currentServerIp.trim();
        }
        return remote != null ? remote : "unknown";
    }

    /** True when a new client connection to {@code serverAddress} should get the handler (krypton does the same job itself). */
    public static boolean shouldInstall(boolean kryptonLoaded, String serverAddress) {
        if (!PROPERTY_ON || !enabled || kryptonLoaded) return false;
        String addr = (serverAddress == null || serverAddress.isBlank()) ? "unknown" : serverAddress.trim();
        return HypixelSafetyManager.isAllowedOn(GATE, addr);
    }
}
