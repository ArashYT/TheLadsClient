package com.thelads.core.perf;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PackDiscoveryCacheTest {

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        System.clearProperty(PackDiscoveryCache.ENABLED_PROP);
        System.clearProperty(ZipCentralDirIndex.ENABLED_PROP);
        PackDiscoveryCache.clear();
        ZipCentralDirIndex.clear();
    }

    @AfterEach
    void tearDown() {
        System.clearProperty(PackDiscoveryCache.ENABLED_PROP);
        System.clearProperty(ZipCentralDirIndex.ENABLED_PROP);
        PackDiscoveryCache.clear();
        ZipCentralDirIndex.clear();
    }

    @Test
    void discoveryCacheHitsUnchangedZipAndInvalidatesOnSizeOrMtimeChange() throws IOException {
        Path zip = tempDir.resolve("test_pack.zip");
        writeZip(zip, Map.of(
                "pack.mcmeta", "{\"pack\":{\"description\":\"v1\"}}",
                "assets/minecraft/textures/block/stone.png", "v1"
        ));

        AtomicInteger loads = new AtomicInteger();
        String first = PackDiscoveryCache.getOrCompute(zip, "assets", () -> "meta-" + loads.incrementAndGet());
        String second = PackDiscoveryCache.getOrCompute(zip, "assets", () -> "meta-" + loads.incrementAndGet());
        assertEquals("meta-1", first);
        assertEquals("meta-1", second);
        assertEquals(1, loads.get(), "Unchanged zip must hit discovery cache");

        // Mutate content/size -> must invalidate immediately (never served stale)
        writeZip(zip, Map.of(
                "pack.mcmeta", "{\"pack\":{\"description\":\"v2-longer-description\"}}",
                "assets/minecraft/textures/block/stone.png", "v2-updated-bytes"
        ));
        String afterSizeChange = PackDiscoveryCache.getOrCompute(zip, "assets", () -> "meta-" + loads.incrementAndGet());
        assertEquals("meta-2", afterSizeChange);
        assertEquals(2, loads.get(), "Modified zip size must invalidate discovery cache");

        // Same size, mtime changed -> must invalidate immediately (never served stale)
        FileTime bumped = FileTime.from(Instant.now().plusSeconds(120));
        Files.setLastModifiedTime(zip, bumped);
        String afterMtimeChange = PackDiscoveryCache.getOrCompute(zip, "assets", () -> "meta-" + loads.incrementAndGet());
        assertEquals("meta-3", afterMtimeChange);
        assertEquals(3, loads.get(), "Modified zip mtime must invalidate discovery cache");
    }

    @Test
    void discoveryCacheHitsUnchangedDirAndInvalidatesOnMcmetaChange() throws IOException {
        Path dir = Files.createDirectory(tempDir.resolve("dir_pack"));
        Path mcmeta = dir.resolve("pack.mcmeta");
        Files.writeString(mcmeta, "{\"pack\":{\"description\":\"dir-v1\"}}", StandardCharsets.UTF_8);

        AtomicInteger loads = new AtomicInteger();
        assertEquals("d1", PackDiscoveryCache.getOrCompute(dir, "assets", () -> "d" + loads.incrementAndGet()));
        assertEquals("d1", PackDiscoveryCache.getOrCompute(dir, "assets", () -> "d" + loads.incrementAndGet()));
        assertEquals(1, loads.get());

        // Change pack.mcmeta with same length + bumped mtime
        Files.writeString(mcmeta, "{\"pack\":{\"description\":\"dir-v2\"}}", StandardCharsets.UTF_8);
        Files.setLastModifiedTime(mcmeta, FileTime.from(Instant.now().plusSeconds(60)));
        assertEquals("d2", PackDiscoveryCache.getOrCompute(dir, "assets", () -> "d" + loads.incrementAndGet()));
        assertEquals(2, loads.get(), "Modified pack.mcmeta must invalidate directory pack cache");
    }

    @Test
    void discoveryCacheKillSwitchDisablesCaching() throws IOException {
        System.setProperty(PackDiscoveryCache.ENABLED_PROP, "false");
        assertFalse(PackDiscoveryCache.isEnabled());

        Path zip = tempDir.resolve("disabled.zip");
        writeZip(zip, Map.of("pack.mcmeta", "{}"));

        AtomicInteger loads = new AtomicInteger();
        assertEquals("m1", PackDiscoveryCache.getOrCompute(zip, "assets", () -> "m" + loads.incrementAndGet()));
        assertEquals("m2", PackDiscoveryCache.getOrCompute(zip, "assets", () -> "m" + loads.incrementAndGet()));
        assertEquals(2, loads.get());
        assertEquals(0, PackDiscoveryCache.size());
    }

    @Test
    void zipIndexMatchesZipFileEntriesOneToOneAndSupportsOverlays() throws IOException {
        Path zip = tempDir.resolve("full_pack.zip");
        writeZip(zip, Map.of(
                "pack.mcmeta", "{}",
                "pack.png", "png",
                "assets/minecraft/textures/block/stone.png", "s",
                "assets/minecraft/textures/block/dirt.png", "d",
                "assets/minecraft/lang/en_us.json", "{}",
                "assets/custom_mod/models/item/sword.json", "{}",
                "assets/BAD_NS/textures/x.png", "bad",
                "data/minecraft/recipes/foo.json", "{}",
                "overlay_26/assets/minecraft/textures/block/stone.png", "o",
                "overlay_26/assets/extra/sounds.json", "{}"
        ));

        Set<String> overlays = Set.of("overlay_26");
        List<String> loggedBad = new ArrayList<>();
        try (ZipFile zf = new ZipFile(zip.toFile())) {
            ZipCentralDirIndex idx = ZipCentralDirIndex.getOrBuild(zip, zf, overlays, loggedBad::add);
            assertNotNull(idx);
            assertEquals(List.of("BAD_NS"), loggedBad);

            // Differential check: every non-dir entry in ZipFile is in idx.hasEntry(...)
            Enumeration<? extends ZipEntry> en = zf.entries();
            Set<String> expectedEntries = new HashSet<>();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                if (!e.isDirectory()) {
                    expectedEntries.add(e.getName());
                    assertTrue(idx.hasEntry(e.getName()), "Missing entry: " + e.getName());
                }
            }
            assertEquals(expectedEntries.size(), idx.totalEntryCount());
            assertFalse(idx.hasEntry("assets/minecraft/textures/block/does_not_exist.png"));

            // Namespaces match vanilla rules (valid [a-z0-9_.-] only, separated by prefix + type)
            assertEquals(Set.of("minecraft", "custom_mod"), idx.getNamespaces("", "assets"));
            assertEquals(Set.of("minecraft"), idx.getNamespaces("", "data"));
            assertEquals(Set.of("minecraft", "extra"), idx.getNamespaces("overlay_26", "assets"));

            // Differential prefix listing matches brute-force ZipFile scan
            List<String> expectedBlocks = expectedEntries.stream()
                    .filter(s -> s.startsWith("assets/minecraft/textures/block/"))
                    .sorted()
                    .toList();
            assertEquals(expectedBlocks, idx.listPrefix("", "assets/minecraft/textures/block/"));
            assertEquals(
                    List.of("overlay_26/assets/minecraft/textures/block/stone.png"),
                    idx.listPrefix("overlay_26", "overlay_26/assets/minecraft/textures/block/"));
            assertEquals(Collections.emptyList(), idx.listPrefix("", "assets/minecraft/shaders/"));

            // Unchanged zip returns exact same cached index instance
            ZipCentralDirIndex second = ZipCentralDirIndex.getOrBuild(zip, zf, overlays, null);
            assertSame(idx, second, "Unchanged zip must hit persistent index cache");
        }
    }

    @Test
    void zipIndexInvalidatesImmediatelyWhenZipModified() throws IOException {
        Path zip = tempDir.resolve("mutating_pack.zip");
        writeZip(zip, Map.of(
                "pack.mcmeta", "{}",
                "assets/minecraft/textures/a.png", "1"
        ));

        ZipCentralDirIndex first;
        try (ZipFile zf = new ZipFile(zip.toFile())) {
            first = ZipCentralDirIndex.getOrBuild(zip, zf, Set.of(), null);
            assertNotNull(first);
            assertTrue(first.hasEntry("assets/minecraft/textures/a.png"));
            assertFalse(first.hasEntry("assets/minecraft/textures/b.png"));
        }

        // Replace zip on disk with different content + bumped mtime
        writeZip(zip, Map.of(
                "pack.mcmeta", "{}",
                "assets/minecraft/textures/b.png", "222"
        ));
        Files.setLastModifiedTime(zip, FileTime.from(Instant.now().plusSeconds(90)));

        try (ZipFile zf = new ZipFile(zip.toFile())) {
            ZipCentralDirIndex second = ZipCentralDirIndex.getOrBuild(zip, zf, Set.of(), null);
            assertNotNull(second);
            assertNotSame(first, second, "Changed zip must never be served stale");
            assertFalse(second.hasEntry("assets/minecraft/textures/a.png"));
            assertTrue(second.hasEntry("assets/minecraft/textures/b.png"));
        }
    }

    @Test
    void zipIndexKillSwitchDisablesIndex() throws IOException {
        System.setProperty(ZipCentralDirIndex.ENABLED_PROP, "false");
        assertFalse(ZipCentralDirIndex.isEnabled());

        Path zip = tempDir.resolve("disabled_idx.zip");
        writeZip(zip, Map.of("assets/minecraft/textures/a.png", "1"));
        try (ZipFile zf = new ZipFile(zip.toFile())) {
            assertNull(ZipCentralDirIndex.getOrBuild(zip, zf, Set.of(), null));
        }
        assertEquals(0, ZipCentralDirIndex.cacheSize());
    }

    private static void writeZip(Path path, Map<String, String> entries) throws IOException {
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(path))) {
            for (Map.Entry<String, String> e : entries.entrySet()) {
                zos.putNextEntry(new ZipEntry(e.getKey()));
                zos.write(e.getValue().getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
            }
        }
    }
}
