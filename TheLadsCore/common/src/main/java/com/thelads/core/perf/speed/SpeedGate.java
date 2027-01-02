package com.thelads.core.perf.speed;

import com.thelads.core.client.HypixelSafetyManager;
import com.thelads.core.client.bridge.LadsGameBridge;

/**
 * Anti-ban gate of the Lads Speed methods that change what or when the client sends: only in singleplayer and LAN, on our own
 * servers, on servers known to allow it, or after the player's per-server bypass. Closed in the menus and when anything fails.
 */
public final class SpeedGate {
    /** Gate key in {@link HypixelSafetyManager} (also stored in server_bypasses.json). */
    public static final String GATE = "LadsSpeedNetwork";
    /** Mirrored from {@link Speed#NETWORK_OPTION}. */
    static volatile boolean enabled = true;
    /** (epoch << 1) | allowed; epochs start at 1, so 0 matches none. */
    private static volatile long cached;

    private SpeedGate() {}

    public static boolean allowed() {
        if (!enabled) return false;
        try {
            long epoch = HypixelSafetyManager.currentEpoch(), c = cached;
            if (c >>> 1 == epoch) return (c & 1L) != 0;
            boolean allowed = LadsGameBridge.get().isIngame() && HypixelSafetyManager.isAllowed(GATE);
            if (HypixelSafetyManager.currentEpoch() == epoch) cached = epoch << 1 | (allowed ? 1L : 0L);
            return allowed;
        } catch (Throwable e) {
            return false;
        }
    }
}
