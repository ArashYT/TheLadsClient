package com.thelads.core.perf;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Stat-keyed cache for discovered resource/data pack metadata ({@code Pack.Metadata}).
 *
 * <p>Avoids opening every {@code .zip} and re-parsing {@code pack.mcmeta} on every
 * {@code PackRepository.reload()} when files in {@code resourcepacks/} have not changed.
 *
 * <p>Cache keys include normalized path, pack type, file size, and nanosecond mtime
 * (plus {@code pack.mcmeta} size/mtime and root directory mtime for directory packs).
 * Any modification to a pack invalidates its entry immediately so a changed pack is
 * never served stale.
 *
 * <p>Kill switch: {@code -Dlads.packDiscoveryCache=false}.
 * Anti-Ban: 100% local filesystem metadata cache; sends no packets.
 */
public final class PackDiscoveryCache {
    public static final String ENABLED_PROP = "lads.packDiscoveryCache";
    private static final int MAX_ENTRIES = 512;

    private static final ConcurrentHashMap<PathKey, Entry> CACHE = new ConcurrentHashMap<>();

    private PackDiscoveryCache() {}

    public static boolean isEnabled() {
        return !"false".equalsIgnoreCase(System.getProperty(ENABLED_PROP));
    }

    /**
     * Returns the cached metadata for {@code packPath} if its on-disk stat stamp matches,
     * otherwise computes it via {@code loader} and caches non-null results.
     */
    @SuppressWarnings("unchecked")
    public static <T> T getOrCompute(Path packPath, String packTypeKey, Supplier<T> loader) {
        if (!isEnabled() || packPath == null || packTypeKey == null) {
            return loader.get();
        }
        Stamp stamp = stat(packPath);
        if (stamp == null) {
            return loader.get();
        }
        PathKey key = new PathKey(normalize(packPath), packTypeKey);
        Entry existing = CACHE.get(key);
        if (existing != null && existing.stamp.equals(stamp)) {
            return (T) existing.value;
        }
        T computed = loader.get();
        if (computed != null) {
            if (CACHE.size() >= MAX_ENTRIES) {
                evictHalf();
            }
            CACHE.put(key, new Entry(stamp, computed));
        } else {
            CACHE.remove(key);
        }
        return computed;
    }

    public static void clear() {
        CACHE.clear();
    }

    public static int size() {
        return CACHE.size();
    }

    static Stamp stat(Path packPath) {
        try {
            BasicFileAttributes attrs = Files.readAttributes(packPath, BasicFileAttributes.class);
            if (attrs.isRegularFile()) {
                return new Stamp(
                        false,
                        attrs.size(),
                        attrs.lastModifiedTime().to(TimeUnit.NANOSECONDS),
                        0L);
            }
            if (attrs.isDirectory()) {
                Path mcmeta = packPath.resolve("pack.mcmeta");
                BasicFileAttributes metaAttrs = Files.readAttributes(mcmeta, BasicFileAttributes.class);
                if (!metaAttrs.isRegularFile()) {
                    return null;
                }
                return new Stamp(
                        true,
                        metaAttrs.size(),
                        metaAttrs.lastModifiedTime().to(TimeUnit.NANOSECONDS),
                        attrs.lastModifiedTime().to(TimeUnit.NANOSECONDS));
            }
            return null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String normalize(Path path) {
        return path.toAbsolutePath().normalize().toString();
    }

    private static void evictHalf() {
        int target = MAX_ENTRIES / 2;
        Iterator<Map.Entry<PathKey, Entry>> it = CACHE.entrySet().iterator();
        while (CACHE.size() > target && it.hasNext()) {
            it.next();
            it.remove();
        }
    }

    private record PathKey(String normalizedPath, String packTypeKey) {}

    record Stamp(boolean isDirectory, long primarySize, long primaryMtimeNanos, long secondaryMtimeNanos) {}

    private record Entry(Stamp stamp, Object value) {
        private Entry {
            Objects.requireNonNull(stamp);
            Objects.requireNonNull(value);
        }
    }
}
