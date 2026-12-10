package com.thelads.core.perf;

/**
 * Independent kill switches for MC 26.4 integrated-server worldgen optimizations (B11).
 *
 * <p>Every optimization defaults to ON and can be disabled individually via JVM system property:
 * <ul>
 *   <li>{@code -Dlads.wg.featureCache=false} — W2: {@code ChunkGenerator.applyBiomeDecoration} structure &amp; biome-feature index cache</li>
 *   <li>{@code -Dlads.wg.materialPool=false} — W3a: {@code MaterialRuleContext} 3D/2D {@code DensityBuffer} pooling</li>
 *   <li>{@code -Dlads.wg.fastHeightmap=false} — W5: section-skipping bitmask {@code Heightmap.primeHeightmaps}</li>
 * </ul>
 * All three are strictly integrated-server only (never active on dedicated servers or remote multiplayer).
 */
public final class WorldGenPerfConfig {
    public static final String PROP_FEATURE_CACHE = "lads.wg.featureCache";
    public static final String PROP_MATERIAL_POOL = "lads.wg.materialPool";
    public static final String PROP_FAST_HEIGHTMAP = "lads.wg.fastHeightmap";

    private WorldGenPerfConfig() {}

    public static boolean isFeatureCacheEnabled() {
        return isEnabled(PROP_FEATURE_CACHE);
    }

    public static boolean isMaterialPoolEnabled() {
        return isEnabled(PROP_MATERIAL_POOL);
    }

    public static boolean isFastHeightmapEnabled() {
        return isEnabled(PROP_FAST_HEIGHTMAP);
    }

    private static boolean isEnabled(String prop) {
        String value = System.getProperty(prop);
        return value == null || !"false".equalsIgnoreCase(value.trim());
    }

    public static String summary() {
        return "featureCache=" + isFeatureCacheEnabled()
                + ",materialPool=" + isMaterialPoolEnabled()
                + ",fastHeightmap=" + isFastHeightmapEnabled();
    }
}
