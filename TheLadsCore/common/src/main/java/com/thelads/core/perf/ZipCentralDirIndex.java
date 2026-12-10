package com.thelads.core.perf;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Persistent, stat-validated central-directory index for zip resource packs.
 *
 * <p>Replaces per-reload regex {@code path.split("/")} scanning and {@code TreeSet}
 * construction with a single-pass {@code indexOf('/')} parse into compact sorted
 * {@code String[]} tables, O(1) negative lookup via {@code HashSet<String>}, and O(1)
 * namespace lookup. Cached across reloads keyed by {@code (normalizedPath, size, mtimeNanos,
 * overlayPrefixes)} so an unchanged zip is parsed once, while a modified zip is invalidated
 * immediately and never served stale.
 *
 * <p>Kill switch: {@code -Dlads.zipIndexCache=false}.
 * Anti-Ban: 100% local zip indexing; sends no packets.
 */
public final class ZipCentralDirIndex {
    public static final String ENABLED_PROP = "lads.zipIndexCache";
    private static final int MAX_CACHED_ZIPS = 512;
    private static final String[] EMPTY_STRINGS = new String[0];

    private static final ConcurrentHashMap<String, CachedEntry> CACHE = new ConcurrentHashMap<>();

    private final Set<String> allEntries;
    private final Map<String, String[]> sortedFilesByPrefix;
    private final Map<String, Map<String, Set<String>>> namespacesByPrefix;
    private final List<String> invalidNamespaces;
    private final int indexedFileCount;

    private ZipCentralDirIndex(
            Set<String> allEntries,
            Map<String, String[]> sortedFilesByPrefix,
            Map<String, Map<String, Set<String>>> namespacesByPrefix,
            List<String> invalidNamespaces,
            int indexedFileCount) {
        this.allEntries = allEntries;
        this.sortedFilesByPrefix = sortedFilesByPrefix;
        this.namespacesByPrefix = namespacesByPrefix;
        this.invalidNamespaces = invalidNamespaces;
        this.indexedFileCount = indexedFileCount;
    }

    public static boolean isEnabled() {
        return !"false".equalsIgnoreCase(System.getProperty(ENABLED_PROP));
    }

    /**
     * Returns a cached index for {@code zipPath} if {@code (size, mtimeNanos, overlayPrefixes)}
     * match, otherwise scans {@code zipFile}'s central directory once and caches the result.
     *
     * <p>Returns {@code null} when disabled via {@code -Dlads.zipIndexCache=false}.
     */
    public static ZipCentralDirIndex getOrBuild(
            Path zipPath,
            ZipFile zipFile,
            Set<String> overlayPrefixes,
            Consumer<String> invalidNamespaceLogger) {
        if (!isEnabled() || zipFile == null) {
            return null;
        }
        Set<String> normalizedOverlays = normalizeOverlays(overlayPrefixes);
        Stamp stamp = zipPath != null ? stat(zipPath) : null;
        String key = zipPath != null ? zipPath.toAbsolutePath().normalize().toString() : null;

        if (key != null && stamp != null) {
            CachedEntry cached = CACHE.get(key);
            if (cached != null
                    && cached.stamp.equals(stamp)
                    && cached.overlayPrefixes.equals(normalizedOverlays)) {
                return cached.index;
            }
        }

        ZipCentralDirIndex built = build(zipFile, normalizedOverlays);
        if (invalidNamespaceLogger != null) {
            for (String bad : built.invalidNamespaces) {
                invalidNamespaceLogger.accept(bad);
            }
        }
        if (key != null && stamp != null) {
            if (CACHE.size() >= MAX_CACHED_ZIPS) {
                evictHalf();
            }
            CACHE.put(key, new CachedEntry(stamp, normalizedOverlays, built));
        }
        return built;
    }

    /** Builds an uncached index directly from an open {@link ZipFile}. */
    public static ZipCentralDirIndex build(ZipFile zipFile, Set<String> overlayPrefixes) {
        Set<String> overlays = normalizeOverlays(overlayPrefixes);
        HashSet<String> allEntries = new HashSet<>(Math.max(16, zipFile.size()));
        Map<String, ArrayList<String>> filesByPrefix = new HashMap<>();
        Map<String, Map<String, Set<String>>> nsByPrefix = new HashMap<>();
        List<String> badNamespaces = new ArrayList<>();
        int indexed = 0;

        Enumeration<? extends ZipEntry> entries = zipFile.entries();
        while (entries.hasMoreElements()) {
            ZipEntry entry = entries.nextElement();
            if (entry.isDirectory()) {
                continue;
            }
            String path = entry.getName();
            if (path == null || path.isEmpty()) {
                continue;
            }
            allEntries.add(path);

            int s1 = path.indexOf('/');
            if (s1 <= 0) {
                continue;
            }
            String first = path.substring(0, s1);
            boolean isOverlay = !overlays.isEmpty() && overlays.contains(first);

            String prefix;
            String type;
            String namespace;
            if (isOverlay) {
                int s2 = path.indexOf('/', s1 + 1);
                if (s2 <= s1 + 1) {
                    continue;
                }
                int s3 = path.indexOf('/', s2 + 1);
                if (s3 <= s2 + 1) {
                    continue;
                }
                prefix = first;
                type = path.substring(s1 + 1, s2);
                namespace = path.substring(s2 + 1, s3);
            } else {
                int s2 = path.indexOf('/', s1 + 1);
                if (s2 <= s1 + 1) {
                    continue;
                }
                prefix = "";
                type = first;
                namespace = path.substring(s1 + 1, s2);
            }

            if (isValidNamespace(namespace)) {
                nsByPrefix
                        .computeIfAbsent(prefix, k -> new HashMap<>())
                        .computeIfAbsent(type, k -> new HashSet<>())
                        .add(namespace);
            } else {
                badNamespaces.add(namespace);
            }

            filesByPrefix.computeIfAbsent(prefix, k -> new ArrayList<>()).add(path);
            indexed++;
        }

        Map<String, String[]> sortedMap = new HashMap<>(filesByPrefix.size() * 2);
        for (Map.Entry<String, ArrayList<String>> e : filesByPrefix.entrySet()) {
            String[] arr = e.getValue().toArray(EMPTY_STRINGS);
            Arrays.sort(arr);
            sortedMap.put(e.getKey(), arr);
        }

        Map<String, Map<String, Set<String>>> immutableNs = new HashMap<>(nsByPrefix.size() * 2);
        for (Map.Entry<String, Map<String, Set<String>>> e : nsByPrefix.entrySet()) {
            Map<String, Set<String>> inner = new HashMap<>(e.getValue().size() * 2);
            for (Map.Entry<String, Set<String>> t : e.getValue().entrySet()) {
                inner.put(t.getKey(), Collections.unmodifiableSet(t.getValue()));
            }
            immutableNs.put(e.getKey(), Collections.unmodifiableMap(inner));
        }

        return new ZipCentralDirIndex(
                Collections.unmodifiableSet(allEntries),
                Collections.unmodifiableMap(sortedMap),
                Collections.unmodifiableMap(immutableNs),
                badNamespaces.isEmpty() ? List.of() : List.copyOf(badNamespaces),
                indexed);
    }

    /** O(1) check whether the exact non-directory zip entry exists. */
    public boolean hasEntry(String fullZipEntryPath) {
        return allEntries.contains(fullZipEntryPath);
    }

    /** Returns an immutable sorted slice of entries under {@code packPrefix} starting with {@code subPrefix}. */
    public List<String> listPrefix(String packPrefix, String subPrefix) {
        String[] files = sortedFilesByPrefix.get(packPrefix == null ? "" : packPrefix);
        if (files == null || files.length == 0) {
            return List.of();
        }
        int idx = Arrays.binarySearch(files, subPrefix);
        if (idx < 0) {
            idx = -(idx + 1);
        }
        int end = idx;
        while (end < files.length && files[end].startsWith(subPrefix)) {
            end++;
        }
        if (end == idx) {
            return List.of();
        }
        return Arrays.asList(files).subList(idx, end);
    }

    /** Returns the unmodifiable set of valid namespaces for {@code packPrefix} and {@code packTypeDir}. */
    public Set<String> getNamespaces(String packPrefix, String packTypeDir) {
        Map<String, Set<String>> byType = namespacesByPrefix.get(packPrefix == null ? "" : packPrefix);
        if (byType == null) {
            return Set.of();
        }
        return byType.getOrDefault(packTypeDir, Set.of());
    }

    /** Returns the namespaces map (packTypeDir -> Set of namespaces) for {@code packPrefix}. */
    public Map<String, Set<String>> getNamespacesMap(String packPrefix) {
        return namespacesByPrefix.getOrDefault(packPrefix == null ? "" : packPrefix, Map.of());
    }

    public int indexedFileCount() {
        return indexedFileCount;
    }

    public int totalEntryCount() {
        return allEntries.size();
    }

    public static void clear() {
        CACHE.clear();
    }

    public static int cacheSize() {
        return CACHE.size();
    }

    /** Matches Minecraft's {@code Identifier.isValidNamespace}: {@code [a-z0-9_.-]+}. */
    public static boolean isValidNamespace(String ns) {
        if (ns == null || ns.isEmpty()) {
            return false;
        }
        for (int i = 0; i < ns.length(); i++) {
            char c = ns.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z')
                    || (c >= '0' && c <= '9')
                    || c == '_'
                    || c == '.'
                    || c == '-';
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    private static Set<String> normalizeOverlays(Set<String> overlayPrefixes) {
        if (overlayPrefixes == null || overlayPrefixes.isEmpty()) {
            return Set.of();
        }
        HashSet<String> copy = new HashSet<>(overlayPrefixes.size());
        for (String p : overlayPrefixes) {
            if (p != null && !p.isEmpty()) {
                copy.add(p);
            }
        }
        return copy.isEmpty() ? Set.of() : Collections.unmodifiableSet(copy);
    }

    private static Stamp stat(Path path) {
        try {
            BasicFileAttributes attrs = Files.readAttributes(path, BasicFileAttributes.class);
            if (!attrs.isRegularFile()) {
                return null;
            }
            return new Stamp(attrs.size(), attrs.lastModifiedTime().to(TimeUnit.NANOSECONDS));
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void evictHalf() {
        int target = MAX_CACHED_ZIPS / 2;
        Iterator<Map.Entry<String, CachedEntry>> it = CACHE.entrySet().iterator();
        while (CACHE.size() > target && it.hasNext()) {
            it.next();
            it.remove();
        }
    }

    private record Stamp(long size, long mtimeNanos) {}

    private record CachedEntry(Stamp stamp, Set<String> overlayPrefixes, ZipCentralDirIndex index) {}
}
