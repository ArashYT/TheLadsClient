package com.thelads.core.perf;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicIntegerArray;
import java.util.concurrent.atomic.AtomicReferenceArray;

/**
 * Lock-free bounded 2-way set-associative text width cache.
 *
 * <p>Uses a fixed 4,096-slot table (2,048 buckets x 2 ways) with O(1) alternating-way eviction
 * instead of an abrupt full-cache clear cliff, keeping hot HUD/chat/scoreboard widths warm under
 * high string churn. Supports both plain {@link String} keys and styled/formatted text keys.
 *
 * <p>Invalidation occurs on font or language reload via {@link #clear()}.
 * Kill switch: {@code -Dlads.fontWidthCache=false}.
 */
public final class FontWidthCache {
    public static final String ENABLED_PROPERTY = "lads.fontWidthCache";
    public static final int BUCKETS = 2048;
    public static final int WAYS = 2;
    public static final int MAX_ENTRIES = BUCKETS * WAYS; // 4096
    private static final int BUCKET_MASK = BUCKETS - 1;

    public static volatile boolean enabled = !"false".equalsIgnoreCase(System.getProperty(ENABLED_PROPERTY));

    private static final AtomicReferenceArray<Entry> SLOTS = new AtomicReferenceArray<>(MAX_ENTRIES);
    private static final AtomicIntegerArray EVICT_CLOCK = new AtomicIntegerArray(BUCKETS);

    private record Entry(Object key, int width) {}

    /**
     * Immutable value key for a single styled text segment (text + bold + font descriptor).
     */
    public record StyledTextKey(String text, boolean bold, Object font) {
        public StyledTextKey {
            Objects.requireNonNull(text, "text");
        }
    }

    private FontWidthCache() {}

    public static boolean isEnabled() {
        return enabled && !"false".equalsIgnoreCase(System.getProperty(ENABLED_PROPERTY));
    }

    public static void setEnabled(boolean value) {
        enabled = value;
    }

    /**
     * Retrieves the cached width for the given plain string without locking.
     * Returns {@code null} on cache miss or when disabled.
     */
    public static Integer get(String text) {
        return getKey(text);
    }

    /**
     * Stores the computed width for the given plain string using O(1) 2-way slot replacement.
     */
    public static void put(String text, int width) {
        putKey(text, width);
    }

    /**
     * Retrieves the cached width for any immutable value key (plain {@link String} or styled key).
     */
    public static Integer getKey(Object key) {
        if (!isEnabled() || key == null) return null;
        int base = bucketBase(key);
        Entry e0 = SLOTS.get(base);
        if (e0 != null && e0.key.equals(key)) return e0.width;
        Entry e1 = SLOTS.get(base + 1);
        if (e1 != null && e1.key.equals(key)) return e1.width;
        return null;
    }

    /**
     * Stores the computed width for an immutable value key using O(1) 2-way slot replacement.
     */
    public static void putKey(Object key, int width) {
        if (!isEnabled() || key == null) return;
        int bucket = bucketIndex(key);
        int base = bucket << 1;
        Entry entry = new Entry(key, width);

        Entry e0 = SLOTS.get(base);
        if (e0 == null || e0.key.equals(key)) {
            SLOTS.set(base, entry);
            return;
        }
        Entry e1 = SLOTS.get(base + 1);
        if (e1 == null || e1.key.equals(key)) {
            SLOTS.set(base + 1, entry);
            return;
        }
        int way = EVICT_CLOCK.getAndIncrement(bucket) & 1;
        SLOTS.set(base + way, entry);
    }

    /**
     * Invalidation: flushes all cached measurements (called on font, language, or resource pack reload).
     */
    public static void clear() {
        for (int i = 0; i < MAX_ENTRIES; i++) {
            SLOTS.set(i, null);
        }
        ChatAsync.fontsChanged();
    }

    public static int size() {
        int count = 0;
        for (int i = 0; i < MAX_ENTRIES; i++) {
            if (SLOTS.get(i) != null) {
                count++;
            }
        }
        return count;
    }

    private static int bucketIndex(Object key) {
        int h = key.hashCode();
        h ^= (h >>> 16);
        h *= 0x7feb352d;
        h ^= (h >>> 15);
        return h & BUCKET_MASK;
    }

    private static int bucketBase(Object key) {
        return bucketIndex(key) << 1;
    }
}
