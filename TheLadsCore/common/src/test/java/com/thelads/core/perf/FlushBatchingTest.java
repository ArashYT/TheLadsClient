package com.thelads.core.perf;

import com.thelads.core.client.HypixelSafetyManager;
import com.thelads.core.client.bridge.DefaultGameBridge;
import com.thelads.core.client.bridge.LadsGameBridge;
import java.io.File;
import java.net.InetSocketAddress;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class FlushBatchingTest {

    @TempDir
    File tempDir;

    private LadsGameBridge previousBridge;
    private String currentServer = "Singleplayer";
    private boolean savedEnabled;

    @BeforeEach
    void setUp() {
        previousBridge = LadsGameBridge.get();
        savedEnabled = FlushBatching.enabled;
        FlushBatching.enabled = true;
        HypixelSafetyManager.qaOverride = false;
        HypixelSafetyManager.qaAddress = null;
        HypixelSafetyManager.setP2PSession(null, null);
        HypixelSafetyManager.clearTransferTarget();
        HypixelSafetyManager.setBypassFile(new File(tempDir, "server_bypasses.json"));
        LadsGameBridge.set(new DefaultGameBridge() {
            @Override public boolean isIngame() { return true; }
            @Override public String getServerAddress() { return currentServer; }
        });
    }

    @AfterEach
    void tearDown() {
        FlushBatching.enabled = savedEnabled;
        HypixelSafetyManager.qaOverride = false;
        HypixelSafetyManager.qaAddress = null;
        HypixelSafetyManager.setP2PSession(null, null);
        HypixelSafetyManager.clearTransferTarget();
        HypixelSafetyManager.setBypassFile(null);
        LadsGameBridge.set(previousBridge);
    }

    @Test
    void allowedInSingleplayerLanAndOwnServers() {
        assertTrue(FlushBatching.shouldInstall(false, "Singleplayer"));
        assertTrue(FlushBatching.shouldInstall(false, "192.168.1.42:25565"));
        assertTrue(FlushBatching.shouldInstall(false, "10.0.0.5:25565"));
        assertTrue(FlushBatching.shouldInstall(false, "play.arashyt.ca"));
        assertTrue(FlushBatching.shouldInstall(false, "nikzerosmp.my.pebble.host"));
    }

    @Test
    void blockedOnBanningUnknownAndMissingAddresses() {
        assertFalse(FlushBatching.shouldInstall(false, "mc.hypixel.net"));
        assertFalse(FlushBatching.shouldInstall(false, "minemen.club"));
        assertFalse(FlushBatching.shouldInstall(false, "play.unknown-example.org"));
        assertFalse(FlushBatching.shouldInstall(false, "unknown"));
        assertFalse(FlushBatching.shouldInstall(false, null));
        assertFalse(FlushBatching.shouldInstall(false, ""));
        assertFalse(FlushBatching.shouldInstall(false, "   "));
    }

    @Test
    void blockedWhenKryptonLoadedOrOptionDisabled() {
        assertFalse(FlushBatching.shouldInstall(true, "play.arashyt.ca"));
        assertFalse(FlushBatching.shouldInstall(true, "Singleplayer"));

        FlushBatching.enabled = false;
        assertFalse(FlushBatching.shouldInstall(false, "play.arashyt.ca"));
        assertFalse(FlushBatching.shouldInstall(false, "Singleplayer"));
    }

    @Test
    void perServerBypassAllowsOnlyBypassedHostAndUndoBlocksAgain() {
        currentServer = "mc.hypixel.net";
        assertFalse(FlushBatching.shouldInstall(false, "mc.hypixel.net"));
        assertTrue(HypixelSafetyManager.isDisallowed(FlushBatching.GATE));

        HypixelSafetyManager.bypass(FlushBatching.GATE);
        assertTrue(FlushBatching.shouldInstall(false, "mc.hypixel.net"));
        assertFalse(HypixelSafetyManager.isDisallowed(FlushBatching.GATE));
        // Other unknown/banning servers remain blocked.
        assertFalse(FlushBatching.shouldInstall(false, "play.unknown-example.org"));
        assertFalse(FlushBatching.shouldInstall(false, "minemen.club"));

        HypixelSafetyManager.removeBypass(FlushBatching.GATE);
        assertFalse(FlushBatching.shouldInstall(false, "mc.hypixel.net"));
        assertTrue(HypixelSafetyManager.isDisallowed(FlushBatching.GATE));
    }

    @Test
    void resolveAddressPrefersP2pProxyThenServerIpThenRemoteAndFailsClosed() {
        InetSocketAddress remote = InetSocketAddress.createUnresolved("127.0.0.1", 40123);
        HypixelSafetyManager.setP2PSession("p2p:friend", "127.0.0.1:40123");
        assertEquals("127.0.0.1:40123", FlushBatching.resolveAddress("play.arashyt.ca", remote));
        assertFalse(FlushBatching.shouldInstall(false, "127.0.0.1:40123"));

        HypixelSafetyManager.setP2PSession(null, null);
        assertEquals("play.arashyt.ca", FlushBatching.resolveAddress("play.arashyt.ca",
            InetSocketAddress.createUnresolved("203.0.113.10", 25565)));
        assertEquals("203.0.113.10:25565", FlushBatching.resolveAddress(null,
            InetSocketAddress.createUnresolved("203.0.113.10", 25565)));
        assertEquals("203.0.113.10:25565", FlushBatching.resolveAddress("Unknown",
            InetSocketAddress.createUnresolved("203.0.113.10", 25565)));
        assertEquals("unknown", FlushBatching.resolveAddress(null, null));
    }
}
