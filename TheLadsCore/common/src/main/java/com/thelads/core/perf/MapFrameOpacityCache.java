package com.thelads.core.perf;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Bounded per-{@code MapId} opacity cache for {@code MapFrameCache26}.
 *
 * <p>Avoids rescanning all 16,384 bytes of {@code MapItemSavedData.colors} on every 20-tick
 * frame check across large map walls. Entries are invalidated per map ID whenever a map-data
 * packet arrives with a non-empty {@code colorPatch}, and cleared on world/server login.
 *
 * <p>Kill switch: {@code -Dlads.mapFrameOpacityCache=false} (also disabled when {@code -Dlads.mapframes=false}).
 */
public final class MapFrameOpacityCache {
    public static final String ENABLED_PROPERTY = "lads.mapFrameOpacityCache";
    public static final int MAX_ENTRIES = 4096;

    private static final ConcurrentHashMap<Integer, Boolean> CACHE = new ConcurrentHashMap<>(256);

    private MapFrameOpacityCache() {}

    public static boolean isEnabled() {
        return !"false".equalsIgnoreCase(System.getProperty(ENABLED_PROPERTY));
    }

    public static boolean isOpaque(int mapId, byte[] colors) {
        if (colors == null) return false;
        if (!isEnabled()) {
            return scanOpaque(colors);
        }
        Boolean cached = CACHE.get(mapId);
        if (cached != null) {
            return cached;
        }
        boolean opaque = scanOpaque(colors);
        if (CACHE.size() >= MAX_ENTRIES) {
            CACHE.clear();
        }
        CACHE.put(mapId, opaque);
        return opaque;
    }

    public static boolean scanOpaque(byte[] colors) {
        for (byte b : colors) {
            if (((b & 0xFF) >> 2) == 0) {
                return false;
            }
        }
        return true;
    }

    public static void invalidate(int mapId) {
        CACHE.remove(mapId);
    }

    public static void clear() {
        CACHE.clear();
    }

    public static int size() {
        return CACHE.size();
    }
}
