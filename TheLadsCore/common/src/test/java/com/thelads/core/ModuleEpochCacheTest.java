package com.thelads.core;

import com.thelads.core.client.HypixelSafetyManager;
import com.thelads.core.client.bridge.DefaultGameBridge;
import com.thelads.core.client.bridge.LadsGameBridge;
import com.thelads.core.client.ladsapi.LadsApiClient;
import com.thelads.core.config.BoolOption;
import com.thelads.core.config.Module;
import com.thelads.core.config.ModuleManager;
import com.thelads.core.config.SliderOption;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies the epoch cache on Module.isEnabled()/isBlockedByServer() and BoolOption.get()/SliderOption.getValue()
 * never returns stale anti-ban or server-policy state even with zero frames between transitions.
 */
class ModuleEpochCacheTest {
    private static final class MutableBridge extends DefaultGameBridge {
        volatile boolean ingame;
        volatile String address = "Singleplayer";

        @Override public boolean isIngame() { return ingame; }
        @Override public String getServerAddress() { return address; }
    }

    private LadsGameBridge previousBridge;
    private MutableBridge bridge;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        previousBridge = LadsGameBridge.get();
        bridge = new MutableBridge();
        LadsGameBridge.set(bridge);
        HypixelSafetyManager.qaOverride = false;
        HypixelSafetyManager.qaAddress = null;
        HypixelSafetyManager.setP2PSession(null, null);
        HypixelSafetyManager.setBypassFile(new File(tempDir.toFile(), "server_bypasses.json"));
        LadsApiClient.install(b -> {}, "26.4");
        LadsApiClient.reset();
        Module sc = ModuleManager.getInstance().getModule("Server Control");
        if (sc != null && sc.getOption("Let servers change my Lads settings") instanceof BoolOption allow) {
            allow.set(true);
        }
    }

    @AfterEach
    void tearDown() {
        LadsApiClient.reset();
        HypixelSafetyManager.qaOverride = false;
        HypixelSafetyManager.qaAddress = null;
        HypixelSafetyManager.setP2PSession(null, null);
        HypixelSafetyManager.setBypassFile(null);
        LadsGameBridge.set(previousBridge);
        ModuleManager.getInstance().resetToDefaults();
    }

    @Test
    void moduleBlockedImmediatelyAfterSimulatedServerSwitchWithNoFrameBetween() {
        Module minimap = ModuleManager.getInstance().getModule("Minimap");
        assertNotNull(minimap);
        minimap.setEnabled(true);

        // Warm the cache in singleplayer: allowed & enabled.
        bridge.ingame = true;
        bridge.address = "Singleplayer";
        assertFalse(minimap.isBlockedByServer());
        assertTrue(minimap.isEnabled());
        assertTrue(minimap.isEnabled()); // cached hit

        // Immediately switch to a banning server (Hypixel) with no tick/frame in between.
        bridge.address = "mc.hypixel.net";
        assertTrue(minimap.isBlockedByServer(), "Minimap must be blocked immediately on Hypixel");
        assertFalse(minimap.isEnabled(), "Minimap.isEnabled() must flip to false immediately on Hypixel");

        // Switch to an unknown server: still blocked immediately.
        bridge.address = "play.unknown-test-server.example";
        assertTrue(minimap.isBlockedByServer(), "Minimap must stay blocked on unknown server");
        assertFalse(minimap.isEnabled());

        // Switch to our own server: immediately allowed again.
        bridge.address = "arisesmp.arashyt.ca";
        assertFalse(minimap.isBlockedByServer());
        assertTrue(minimap.isEnabled());

        // Switch back to unknown server and disconnect (ingame=false): menus do not block.
        bridge.address = "play.unknown-test-server.example";
        assertFalse(minimap.isEnabled());
        bridge.ingame = false;
        assertFalse(minimap.isBlockedByServer());
        assertTrue(minimap.isEnabled());
    }

    @Test
    void bypassToggleTakesEffectImmediately() {
        Module reach = ModuleManager.getInstance().getModule("ReachDisplay");
        assertNotNull(reach);
        reach.setEnabled(true);

        bridge.ingame = true;
        bridge.address = "play.unknown-test-server.example";

        // Warm cache as blocked.
        assertTrue(reach.isBlockedByServer());
        assertFalse(reach.isEnabled());
        assertFalse(reach.isEnabled()); // cached hit

        // Enable per-server bypass -> must take effect immediately.
        HypixelSafetyManager.bypass("ReachDisplay");
        assertFalse(reach.isBlockedByServer(), "Bypass must unblock immediately");
        assertTrue(reach.isEnabled(), "Bypass must enable immediately");

        // Remove bypass -> must re-block immediately.
        HypixelSafetyManager.removeBypass("ReachDisplay");
        assertTrue(reach.isBlockedByServer(), "Removing bypass must re-block immediately");
        assertFalse(reach.isEnabled(), "Removing bypass must disable immediately");
    }

    @Test
    void policyPacketFlipsBoolAndSliderOptionsAndModuleImmediately() {
        bridge.ingame = true;
        bridge.address = "arisesmp.arashyt.ca";

        Module fullbright = ModuleManager.getInstance().getModule("Fullbright");
        assertNotNull(fullbright);
        SliderOption brightness = (SliderOption) fullbright.getOption("Brightness");
        assertNotNull(brightness);
        brightness.setValue(brightness.getMax());

        Module oldAnim = ModuleManager.getInstance().getModule("1.7 Animations");
        assertNotNull(oldAnim);
        BoolOption swordPose = (BoolOption) oldAnim.getOption("1.7 sword block pose");
        assertNotNull(swordPose);
        swordPose.set(true);

        Module scoreboard = ModuleManager.getInstance().getModule("Scoreboard");
        assertNotNull(scoreboard);
        scoreboard.setEnabled(false);

        // Warm caches before any ServerPolicy arrives.
        assertTrue(swordPose.get());
        assertEquals(brightness.getMax(), brightness.getValue(), 0.001);
        assertFalse(scoreboard.isEnabled());

        // Receive LadsClientAPI hello + policy packet.
        LadsApiClient.receive("{\"t\":\"hello\",\"v\":1,\"server\":\"Lads SMP\",\"caps\":[\"policy\",\"reset\"]}".getBytes(StandardCharsets.UTF_8));
        String policyJson = "{\"t\":\"policy\",\"rev\":1,\"unlisted\":\"inherit\","
            + "\"modules\":{\"Scoreboard\":\"on\"},"
            + "\"options\":{"
            + "  \"Fullbright\":{\"Brightness\":{\"max\":10}},"
            + "  \"1.7 Animations\":{\"1.7 sword block pose\":{\"value\":false}}"
            + "}}";
        LadsApiClient.receive(policyJson.getBytes(StandardCharsets.UTF_8));

        // Every getter must reflect the policy immediately.
        assertFalse(swordPose.get(), "BoolOption.get() must flip immediately on policy packet");
        assertEquals(10.0, brightness.getValue(), 0.001, "SliderOption.getValue() must clamp immediately on policy packet");
        assertTrue(scoreboard.isEnabled(), "Module.isEnabled() must flip to true immediately on policy 'on'");

        // Turning off "Let servers change my Lads settings" must undo forced changes immediately.
        BoolOption allowServerChanges = (BoolOption) ModuleManager.getInstance()
            .getModule("Server Control")
            .getOption("Let servers change my Lads settings");
        allowServerChanges.set(false);
        assertTrue(swordPose.get(), "Refusing server changes must restore BoolOption immediately");
        assertFalse(scoreboard.isEnabled(), "Refusing server changes must restore Module.isEnabled() immediately");

        // Re-enabling server changes must re-apply policy immediately.
        allowServerChanges.set(true);
        assertFalse(swordPose.get());
        assertTrue(scoreboard.isEnabled());

        // Policy reset (server disconnect) must restore own values immediately.
        LadsApiClient.reset();
        assertTrue(swordPose.get());
        assertEquals(brightness.getMax(), brightness.getValue(), 0.001);
        assertFalse(scoreboard.isEnabled());
    }
}
