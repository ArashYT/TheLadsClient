package com.thelads.core.perf;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WorldGenPerfConfigTest {

    @AfterEach
    void clearProps() {
        System.clearProperty(WorldGenPerfConfig.PROP_FEATURE_CACHE);
        System.clearProperty(WorldGenPerfConfig.PROP_MATERIAL_POOL);
        System.clearProperty(WorldGenPerfConfig.PROP_FAST_HEIGHTMAP);
    }

    @Test
    void allEnabledByDefault() {
        assertTrue(WorldGenPerfConfig.isFeatureCacheEnabled());
        assertTrue(WorldGenPerfConfig.isMaterialPoolEnabled());
        assertTrue(WorldGenPerfConfig.isFastHeightmapEnabled());
        assertEquals("featureCache=true,materialPool=true,fastHeightmap=true", WorldGenPerfConfig.summary());
    }

    @Test
    void eachKillSwitchIsIndependent() {
        System.setProperty(WorldGenPerfConfig.PROP_FEATURE_CACHE, "false");
        assertFalse(WorldGenPerfConfig.isFeatureCacheEnabled());
        assertTrue(WorldGenPerfConfig.isMaterialPoolEnabled());
        assertTrue(WorldGenPerfConfig.isFastHeightmapEnabled());

        System.clearProperty(WorldGenPerfConfig.PROP_FEATURE_CACHE);
        System.setProperty(WorldGenPerfConfig.PROP_MATERIAL_POOL, "FALSE");
        assertTrue(WorldGenPerfConfig.isFeatureCacheEnabled());
        assertFalse(WorldGenPerfConfig.isMaterialPoolEnabled());
        assertTrue(WorldGenPerfConfig.isFastHeightmapEnabled());

        System.clearProperty(WorldGenPerfConfig.PROP_MATERIAL_POOL);
        System.setProperty(WorldGenPerfConfig.PROP_FAST_HEIGHTMAP, " false ");
        assertTrue(WorldGenPerfConfig.isFeatureCacheEnabled());
        assertTrue(WorldGenPerfConfig.isMaterialPoolEnabled());
        assertFalse(WorldGenPerfConfig.isFastHeightmapEnabled());
    }

    @Test
    void allKillSwitchesDisabledTogether() {
        System.setProperty(WorldGenPerfConfig.PROP_FEATURE_CACHE, "false");
        System.setProperty(WorldGenPerfConfig.PROP_MATERIAL_POOL, "false");
        System.setProperty(WorldGenPerfConfig.PROP_FAST_HEIGHTMAP, "false");
        assertFalse(WorldGenPerfConfig.isFeatureCacheEnabled());
        assertFalse(WorldGenPerfConfig.isMaterialPoolEnabled());
        assertFalse(WorldGenPerfConfig.isFastHeightmapEnabled());
        assertEquals("featureCache=false,materialPool=false,fastHeightmap=false", WorldGenPerfConfig.summary());
    }
}
