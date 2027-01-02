package com.thelads.core.perf.speed;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonPrimitive;
import com.thelads.core.client.HypixelSafetyManager;
import com.thelads.core.client.bridge.DefaultGameBridge;
import com.thelads.core.client.bridge.LadsGameBridge;
import com.thelads.core.config.ConfigManager;
import com.thelads.core.config.Option;
import com.thelads.core.modules.PerformanceManagerModule;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SpeedFeatureTest {
    @TempDir File dir;
    private LadsGameBridge previousBridge;
    private String server = "Singleplayer";
    private boolean ingame = true;
    private List<Option> options;

    @BeforeEach void setUp() {
        previousBridge = LadsGameBridge.get();
        resetSafety(new File(dir, "server_bypasses.json"));
        LadsGameBridge.set(new DefaultGameBridge() {
            @Override public boolean isIngame() { return ingame; }
            @Override public String getServerAddress() { return server; }
        });
        defaults();
    }

    @AfterEach void tearDown() {
        System.clearProperty("lads.speed");
        System.clearProperty("lads.speed.ui.snappy");
        System.clearProperty("lads.speed.ui.instantKeys");
        defaults();
        resetSafety(null);
        LadsGameBridge.set(previousBridge);
    }

    private static void resetSafety(File bypasses) {
        HypixelSafetyManager.qaOverride = false;
        HypixelSafetyManager.qaAddress = null;
        HypixelSafetyManager.setP2PSession(null, null);
        HypixelSafetyManager.clearTransferTarget();
        HypixelSafetyManager.setBypassFile(bypasses);
    }

    private void defaults() {
        SpeedFeature.setAntimatter(false);
        options = Speed.options();
        options.forEach(Option::reset);
    }

    private Speed.SpeedOption option(String name) {
        return (Speed.SpeedOption) options.stream().filter(o -> o.getName().equals(name)).findFirst().orElseThrow();
    }

    private static void property(String name, String value) {
        System.setProperty(name, value);
        SpeedFeature.refreshAll();
    }

    @Test void defaultsAndNames() {
        Set<String> ids = new HashSet<>(), names = new HashSet<>();
        for (SpeedFeature f : SpeedFeature.values()) {
            assertEquals(f.defaultOn, f.on(), f.id);
            assertTrue(ids.add(f.id), f.id);
            assertSame(f, SpeedFeature.byId(f.id));
            assertTrue(SpeedFeature.GROUPS.containsKey(f.group), f.id);
        }
        for (Option o : new PerformanceManagerModule().getOptions()) assertTrue(names.add(o.getName()), o.getName());
        defaults();
    }

    @Test void antimatterTurnsEverythingOff() {
        property("lads.speed.ui.snappy", "true");
        SpeedFeature.setAntimatter(true);
        assertTrue(Speed.antimatterPresent());
        for (SpeedFeature f : SpeedFeature.values()) assertFalse(f.on(), f.id);
        assertTrue(Speed.hidden(option(Speed.OPTION), true));
        assertEquals(List.of(Speed.OPTION, Speed.STANDS_DOWN), options.stream().filter(o -> !Speed.hidden(o, true))
            .map(o -> ((com.thelads.core.config.LabelOption) o).getText()).toList());
    }

    @Test void jvmSwitches() {
        property("lads.speed.ui.snappy", "false");
        assertFalse(SpeedFeature.UI_SNAPPY.on());
        assertTrue(SpeedFeature.UI_BOOT_FADE.on());
        property("lads.speed.ui.snappy", "true");
        option(SpeedFeature.UI_SNAPPY.title).set(false);
        assertTrue(SpeedFeature.UI_SNAPPY.on(), "the JVM switch beats the saved one");
        property("lads.speed", "false");
        for (SpeedFeature f : SpeedFeature.values()) assertFalse(f.on(), f.id);
    }

    @Test void playerSwitches() {
        option(SpeedFeature.MEM_LAZY_MODELS.title).load(new JsonPrimitive(true));
        assertTrue(SpeedFeature.MEM_LAZY_MODELS.on());
        option(Speed.OPTION).toggle();
        for (SpeedFeature f : SpeedFeature.values()) assertFalse(f.on(), f.id);
        option(Speed.OPTION).toggle();
        assertTrue(SpeedFeature.MEM_LAZY_MODELS.on());
    }

    @Test void networkFeatureNeedsTheServerGate() {
        SpeedFeature f = SpeedFeature.UI_INSTANT_KEYS;
        for (String ok : List.of("Singleplayer", "192.168.1.42:25565", "play.arashyt.ca")) {
            server = ok;
            assertTrue(f.on(), ok);
        }
        property("lads.speed.ui.instantKeys", "true");
        for (String no : List.of("mc.hypixel.net", "play.unknown-example.org", "unknown")) {
            server = no;
            assertFalse(f.on(), no);
            assertTrue(SpeedFeature.UI_SNAPPY.on(), "others do not ask the gate");
        }
        server = "mc.hypixel.net";
        HypixelSafetyManager.bypass(SpeedGate.GATE);
        assertTrue(f.on(), "after the player's own bypass");
        option(Speed.NETWORK_OPTION).set(false);
        assertFalse(f.on());
        option(Speed.NETWORK_OPTION).set(true);
        server = "play.unknown-example.org";
        assertFalse(f.on(), "a bypass counts for its own server only");
        server = "Singleplayer";
        ingame = false;
        assertFalse(f.on(), "menus");
    }

    @Test void failTurnsOffForTheSession() {
        SpeedFeature f = SpeedFeature.byId("mem.probe");
        boolean start = f.atStart();
        try {
            SpeedFeature.fail(f, new IllegalStateException("test"));
            SpeedFeature.fail(f, new IllegalStateException("again"));
            assertFalse(f.on());
            option(f.title).set(true);
            assertFalse(f.on(), "the switch does not bring it back");
            assertEquals(start, f.atStart());
        } finally {
            f.clearFailure();
        }
    }

    @Test void gateFileHoldsOnlyWhatDiffersFromTheDefaults(@TempDir Path game) throws Exception {
        assertEquals("", Speed.gateLine(Map.of()));
        assertEquals("", Speed.gateLine(Map.of(Speed.NETWORK_OPTION, false, SpeedFeature.UI_SNAPPY.title, true)));
        assertEquals("-ui.snappy,+mem.lazyModels", Speed.gateLine(Map.of(SpeedFeature.UI_SNAPPY.title, false, SpeedFeature.MEM_LAZY_MODELS.title, true)));
        assertEquals("off", Speed.gateLine(Map.of(Speed.OPTION, false)));
        Path gate = game.resolve("thelads-mixin-gates.properties");
        Files.writeString(gate, "async=true\nreflex=1\nspeed=off\n");
        assertTrue(ConfigManager.syncReflexGate(game.toFile(), 2));
        assertEquals("async=true\nreflex=2\nspeed=off\n", Files.readString(gate), "the speed line is kept");
    }
}
