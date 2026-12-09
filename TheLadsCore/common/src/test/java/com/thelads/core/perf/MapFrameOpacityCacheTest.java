package com.thelads.core.perf;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class MapFrameOpacityCacheTest {

    @BeforeEach
    void setUp() {
        System.clearProperty(MapFrameOpacityCache.ENABLED_PROPERTY);
        MapFrameOpacityCache.clear();
    }

    @AfterEach
    void tearDown() {
        System.clearProperty(MapFrameOpacityCache.ENABLED_PROPERTY);
        MapFrameOpacityCache.clear();
    }

    @Test
    void cachesOpaqueAndInvalidatesOnColorPatch() {
        byte[] opaqueColors = new byte[128 * 128];
        Arrays.fill(opaqueColors, (byte) 4); // color id 1 -> opaque
        assertTrue(MapFrameOpacityCache.isOpaque(7, opaqueColors));
        assertEquals(1, MapFrameOpacityCache.size());

        // Mutating the array in place without invalidation proves the cached answer is returned (no rescan)
        opaqueColors[100] = 0;
        assertTrue(MapFrameOpacityCache.isOpaque(7, opaqueColors));

        // Color patch packet triggers invalidate(7) -> next read rescans and sees transparent pixel
        MapFrameOpacityCache.invalidate(7);
        assertFalse(MapFrameOpacityCache.isOpaque(7, opaqueColors));
    }

    @Test
    void clearResetsAllMapIds() {
        byte[] opaque = new byte[16];
        Arrays.fill(opaque, (byte) 8);
        assertTrue(MapFrameOpacityCache.isOpaque(1, opaque));
        assertTrue(MapFrameOpacityCache.isOpaque(2, opaque));
        assertEquals(2, MapFrameOpacityCache.size());

        MapFrameOpacityCache.clear();
        assertEquals(0, MapFrameOpacityCache.size());
    }

    @Test
    void killSwitchAlwaysScansLiveBytes() {
        System.setProperty(MapFrameOpacityCache.ENABLED_PROPERTY, "false");
        assertFalse(MapFrameOpacityCache.isEnabled());

        byte[] colors = new byte[16];
        Arrays.fill(colors, (byte) 4);
        assertTrue(MapFrameOpacityCache.isOpaque(42, colors));
        assertEquals(0, MapFrameOpacityCache.size());

        colors[0] = 0;
        assertFalse(MapFrameOpacityCache.isOpaque(42, colors));
    }
}
