package com.thelads.core;

import com.thelads.core.client.HypixelSafetyManager;
import com.thelads.core.client.bridge.DefaultGameBridge;
import com.thelads.core.client.bridge.LadsGameBridge;
import com.thelads.core.config.Module;
import com.thelads.core.config.ModuleManager;
import com.thelads.core.perf.FlushBatching;
import java.io.File;
import java.net.InetSocketAddress;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies anti-ban server-transfer tracking (F2):
 * vanilla preserves the pre-transfer {@code ServerData.ip} across transfer packets,
 * so safety classification and {@link FlushBatching#resolveAddress} must follow the transfer target
 * and fail closed to {@code "unknown"} when the target is missing or invalid.
 */
class TransferSafetyTest {

    @TempDir
    File tempDir;

    private LadsGameBridge previousBridge;
    private String staleServerDataIp;
    private boolean savedFlushEnabled;

    @BeforeEach
    void setUp() {
        previousBridge = LadsGameBridge.get();
        savedFlushEnabled = FlushBatching.enabled;
        FlushBatching.enabled = true;
        staleServerDataIp = "play.arashyt.ca";
        HypixelSafetyManager.qaOverride = false;
        HypixelSafetyManager.qaAddress = null;
        HypixelSafetyManager.setP2PSession(null, null);
        HypixelSafetyManager.clearTransferTarget();
        HypixelSafetyManager.setBypassFile(new File(tempDir, "server_bypasses.json"));
        LadsGameBridge.set(new DefaultGameBridge() {
            @Override public boolean isIngame() { return true; }
            @Override public String getServerAddress() {
                return HypixelSafetyManager.effectiveServerAddress(staleServerDataIp);
            }
        });
    }

    @AfterEach
    void tearDown() {
        FlushBatching.enabled = savedFlushEnabled;
        HypixelSafetyManager.qaOverride = false;
        HypixelSafetyManager.qaAddress = null;
        HypixelSafetyManager.setP2PSession(null, null);
        HypixelSafetyManager.clearTransferTarget();
        HypixelSafetyManager.setBypassFile(null);
        LadsGameBridge.set(previousBridge);
        ModuleManager.getInstance().resetToDefaults();
    }

    private static Module riskyModule(String name) {
        Module m = ModuleManager.getInstance().getModule(name);
        assertNotNull(m, "Module must exist: " + name);
        m.setEnabled(true);
        return m;
    }

    @Test
    void trustedServerTransferringToHypixelOrUnknownImmediatelyBlocksModulesAndFlushBatching() {
        Module minimap = riskyModule("Minimap");
        staleServerDataIp = "play.arashyt.ca";

        // Warm epoch cache on trusted server
        assertTrue(minimap.isEnabled());
        assertFalse(minimap.isBlockedByServer());
        assertTrue(FlushBatching.shouldInstall(false, FlushBatching.resolveAddress(staleServerDataIp,
            InetSocketAddress.createUnresolved("198.51.100.5", 25565))));

        // Server transfers client to Hypixel while ServerData.ip remains play.arashyt.ca
        HypixelSafetyManager.setTransferTarget("mc.hypixel.net", 25565);

        assertEquals("mc.hypixel.net:25565", LadsGameBridge.get().getServerAddress());
        assertTrue(HypixelSafetyManager.isHypixel());
        assertFalse(minimap.isEnabled(), "Cached module must block immediately after transfer to Hypixel");
        assertTrue(minimap.isBlockedByServer());

        String resolved = FlushBatching.resolveAddress(staleServerDataIp,
            InetSocketAddress.createUnresolved("198.51.100.5", 25565));
        assertEquals("mc.hypixel.net:25565", resolved);
        assertFalse(FlushBatching.shouldInstall(false, resolved));

        // Transfer again to an unknown third-party host
        HypixelSafetyManager.setTransferTarget("play.unknown-host.example", 25565);
        assertFalse(HypixelSafetyManager.isHypixel());
        assertFalse(minimap.isEnabled());
        assertEquals(HypixelSafetyManager.Block.UNKNOWN, HypixelSafetyManager.blockOf("Minimap"));
        assertFalse(FlushBatching.shouldInstall(false, FlushBatching.resolveAddress(staleServerDataIp, null)));
    }

    @Test
    void bypassedServerCannotCarryAllowanceAcrossTransfer() {
        Module minimap = riskyModule("Minimap");
        staleServerDataIp = "alpha.unknown-example.org";

        assertFalse(minimap.isEnabled());
        HypixelSafetyManager.bypass("Minimap");
        HypixelSafetyManager.bypass(FlushBatching.GATE);
        assertTrue(minimap.isEnabled());
        assertTrue(FlushBatching.shouldInstall(false, FlushBatching.resolveAddress(staleServerDataIp, null)));

        // Transfer to beta.unknown-example.org while ServerData.ip stays alpha.unknown-example.org
        HypixelSafetyManager.setTransferTarget("beta.unknown-example.org", 25565);
        assertEquals("beta.unknown-example.org", HypixelSafetyManager.currentHost());
        assertFalse(minimap.isEnabled(), "Bypass on alpha must NOT apply after transfer to beta");
        assertTrue(minimap.isBlockedByServer());
        String resolved = FlushBatching.resolveAddress(staleServerDataIp, null);
        assertEquals("beta.unknown-example.org:25565", resolved);
        assertFalse(FlushBatching.shouldInstall(false, resolved));
    }

    @Test
    void missingBlankOrCraftedSingleplayerTransferTargetFailsClosedToUnknown() {
        Module minimap = riskyModule("Minimap");
        staleServerDataIp = "play.arashyt.ca";
        assertTrue(minimap.isEnabled());

        for (String badHost : new String[]{null, "", "   ", "unknown", "Singleplayer", "singleplayer"}) {
            HypixelSafetyManager.setTransferTarget(badHost, 25565);
            assertEquals("unknown", HypixelSafetyManager.getTransferTarget(), "Host '" + badHost + "' must fail closed");
            assertEquals("unknown", LadsGameBridge.get().getServerAddress());
            assertFalse(minimap.isEnabled(), "Trusted ServerData.ip must not leak when transfer host is '" + badHost + "'");
            String resolved = FlushBatching.resolveAddress(staleServerDataIp,
                InetSocketAddress.createUnresolved("192.168.1.10", 25565));
            assertEquals("unknown", resolved);
            assertFalse(FlushBatching.shouldInstall(false, resolved));
        }
    }

    @Test
    void ipv6TransferTargetFormatsCorrectlyAndDisconnectClearsOverride() {
        staleServerDataIp = "play.arashyt.ca";
        HypixelSafetyManager.setTransferTarget("2001:db8::1", 25565);
        assertEquals("[2001:db8::1]:25565", LadsGameBridge.get().getServerAddress());
        assertEquals("[2001:db8::1]:25565", FlushBatching.resolveAddress(staleServerDataIp, null));
        assertFalse(FlushBatching.shouldInstall(false, FlushBatching.resolveAddress(staleServerDataIp, null)));

        // Clearing transfer target on normal disconnect/connect restores normal ServerData.ip resolution
        HypixelSafetyManager.clearTransferTarget();
        assertNull(HypixelSafetyManager.getTransferTarget());
        assertEquals("play.arashyt.ca", LadsGameBridge.get().getServerAddress());
        assertEquals("play.arashyt.ca", FlushBatching.resolveAddress(staleServerDataIp, null));
        assertTrue(FlushBatching.shouldInstall(false, FlushBatching.resolveAddress(staleServerDataIp, null)));
    }
}
