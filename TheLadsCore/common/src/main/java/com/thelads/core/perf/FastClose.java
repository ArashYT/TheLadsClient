package com.thelads.core.perf;

/**
 * Fast loading-screen close: once the server's loading packets are in, "Loading terrain" draws nothing, so the world shows through
 * until vanilla closes the screen itself. Anti-ban: visual only. Never touch the ready check or close the screen early:
 * ClientPacketListener uses the same check to send ServerboundPlayerLoadedPacket, and handleKeybinds runs as soon as no screen is
 * open, so either one sends packets earlier than a vanilla client can. Kill switch {@code -Dlads.fastClose=false}.
 */
public final class FastClose {
    static final String PROP = "lads.fastClose";

    private FastClose() {}

    public static boolean on() { return !"false".equalsIgnoreCase(System.getProperty(PROP)); }

    /** On LevelLoadTracker (1.21.11 and up): whether the loading packets of the current level are in. */
    public interface Tracker {
        boolean lads$levelPacketsReceived();
    }

    /** On ReceivingLevelScreen (1.21.1), which cannot reach its LevelLoadStatusManager: told when the packets are in. */
    public interface Waiting {
        void lads$markLevelPacketsReceived();
    }
}
