package com.thelads.core.client.pack;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

public class PackAssetMaskTest {

    @AfterEach
    public void tearDown() {
        System.clearProperty(PackAssetMask.ENABLED_PROPERTY);
        PackAssetMask.endReload();
    }

    @Test
    public void testZipPackInspection(@TempDir Path tempDir) throws IOException {
        Path emptyMetaZip = tempDir.resolve("meta_only.zip");
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(emptyMetaZip))) {
            zos.putNextEntry(new ZipEntry("pack.mcmeta"));
            zos.write("{}".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        assertEquals(0, PackAssetMask.getMask(emptyMetaZip));

        Path textureOnlyZip = tempDir.resolve("textures_only.zip");
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(textureOnlyZip))) {
            zos.putNextEntry(new ZipEntry("pack.mcmeta"));
            zos.write("{}".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("assets/minecraft/textures/items/diamond_sword.png"));
            zos.write(new byte[] {1, 2, 3});
            zos.closeEntry();
        }
        assertEquals(PackAssetMask.TEXTURES, PackAssetMask.getMask(textureOnlyZip));

        Path soundAndFontZip = tempDir.resolve("sound_font.zip");
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(soundAndFontZip))) {
            zos.putNextEntry(new ZipEntry("assets/minecraft/sounds/random/orb.ogg"));
            zos.write(new byte[] {1});
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("assets/minecraft/textures/font/ascii.png"));
            zos.write(new byte[] {2});
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("assets/minecraft/shaders/core/rendertype_solid.fsh"));
            zos.write(new byte[] {3});
            zos.closeEntry();
        }
        int mask = PackAssetMask.getMask(soundAndFontZip);
        assertEquals(PackAssetMask.SOUNDS | PackAssetMask.FONTS | PackAssetMask.SHADERS, mask);

        Path postEffectAndItemsZip = tempDir.resolve("post_effect_items.zip");
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(postEffectAndItemsZip))) {
            zos.putNextEntry(new ZipEntry("assets/minecraft/post_effect/blur.json"));
            zos.write("{}".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("assets/minecraft/items/diamond_sword.json"));
            zos.write("{}".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        assertEquals(
            PackAssetMask.SHADERS | PackAssetMask.MODELS_BLOCKSTATES,
            PackAssetMask.getMask(postEffectAndItemsZip)
        );
    }

    @Test
    public void testDirectoryPackInspection(@TempDir Path tempDir) throws IOException {
        Path dirPack = Files.createDirectories(tempDir.resolve("dirPack"));
        Files.writeString(dirPack.resolve("pack.mcmeta"), "{}");
        Path blockTex = Files.createDirectories(dirPack.resolve("assets/minecraft/textures/block"));
        Files.write(blockTex.resolve("stone.png"), new byte[] {1});
        assertEquals(PackAssetMask.TEXTURES, PackAssetMask.getMask(dirPack));

        Path dirPack2 = Files.createDirectories(tempDir.resolve("dirPack2"));
        Files.createDirectories(dirPack2.resolve("assets/minecraft/lang"));
        Files.writeString(dirPack2.resolve("assets/minecraft/lang/en_us.json"), "{}");
        Files.createDirectories(dirPack2.resolve("assets/minecraft/optifine/cem"));
        Files.writeString(dirPack2.resolve("assets/minecraft/optifine/cem/cow.jem"), "{}");
        Files.createDirectories(dirPack2.resolve("assets/minecraft/post_effect"));
        Files.writeString(dirPack2.resolve("assets/minecraft/post_effect/sobel.json"), "{}");
        Files.createDirectories(dirPack2.resolve("assets/minecraft/items"));
        Files.writeString(dirPack2.resolve("assets/minecraft/items/stick.json"), "{}");

        int mask = PackAssetMask.getMask(dirPack2);
        assertEquals(
            PackAssetMask.LANG | PackAssetMask.CEM_RANDOM_ENTITIES | PackAssetMask.SHADERS | PackAssetMask.MODELS_BLOCKSTATES,
            mask
        );
    }

    @Test
    public void testOverlayEntriesCountLikeRoot(@TempDir Path tempDir) throws IOException {
        assertEquals(PackAssetMask.MODELS_BLOCKSTATES, PackAssetMask.classifyEntryPath("overlay_1_21/assets/minecraft/models/item/a.json"));
        assertEquals(0, PackAssetMask.classifyEntryPath("a/b/assets/minecraft/models/item/a.json"));

        Path zip = tempDir.resolve("overlay.zip");
        writeZip(zip, Map.of(
                "pack.mcmeta", "{\"pack\":{}}",
                "assets/minecraft/lang/en_us.json", "{}",
                "ov/assets/minecraft/textures/block/stone.png", "x"));
        assertEquals(PackAssetMask.LANG | PackAssetMask.TEXTURES, PackAssetMask.getMask(zip));

        Path dir = tempDir.resolve("overlayDir");
        Files.createDirectories(dir.resolve("ov/assets/minecraft/sounds"));
        Files.writeString(dir.resolve("ov/assets/minecraft/sounds/a.ogg"), "x");
        assertEquals(PackAssetMask.SOUNDS, PackAssetMask.getMask(dir));
    }

    @Test
    public void testFilterBlockMeansEverythingMayChange(@TempDir Path tempDir) throws IOException {
        String meta = "{\"pack\":{},\"filter\":{\"block\":[{\"namespace\":\"minecraft\",\"path\":\"models/.*\"}]}}";
        Path zip = tempDir.resolve("filter.zip");
        writeZip(zip, Map.of("pack.mcmeta", meta, "assets/minecraft/lang/en_us.json", "{}"));
        assertEquals(PackAssetMask.ALL, PackAssetMask.getMask(zip));

        Path dir = tempDir.resolve("filterDir");
        Files.createDirectories(dir.resolve("assets/minecraft/lang"));
        Files.writeString(dir.resolve("assets/minecraft/lang/en_us.json"), "{}");
        Files.writeString(dir.resolve("pack.mcmeta"), meta, StandardCharsets.UTF_8);
        assertEquals(PackAssetMask.ALL, PackAssetMask.getMask(dir));
    }

    @Test
    public void testKillSwitchDisablesSkipping() {
        System.setProperty(PackAssetMask.ENABLED_PROPERTY, "false");
        assertFalse(PackAssetMask.isEnabled());
        PackAssetMask.beginPackSwitchReload(0, 0);
        PackAssetMask.onReloadStart();
        assertFalse(PackAssetMask.isPackSwitchReload());
        assertEquals(PackAssetMask.ALL, PackAssetMask.getActiveReloadMask());
        assertFalse(PackAssetMask.shouldSkipSounds());
        assertFalse(PackAssetMask.shouldSkipLang());
        assertFalse(PackAssetMask.shouldSkipFonts());
        assertFalse(PackAssetMask.shouldSkipModelsBlockstates());
        assertFalse(PackAssetMask.shouldSkipShaders());
        assertFalse(PackAssetMask.shouldSkipCemRandomEntities());
        assertFalse(PackAssetMask.shouldSkipTextures());
    }

    @Test
    public void testDifferentialMaskedVsUnmaskedResourceListing(@TempDir Path tempDir) throws IOException {
        Path baseZip = tempDir.resolve("base.zip");
        Map<String, String> baseEntries = new java.util.TreeMap<>();
        baseEntries.put("pack.mcmeta", "{\"pack\":{\"pack_format\":65}}");
        baseEntries.put("assets/minecraft/lang/en_us.json", "{\"a\":\"base\"}");
        baseEntries.put("assets/minecraft/font/default.json", "{\"providers\":[]}");
        baseEntries.put("assets/minecraft/sounds/ui/click.ogg", "base-ogg");
        baseEntries.put("assets/minecraft/models/item/stick.json", "{\"parent\":\"base\"}");
        baseEntries.put("assets/minecraft/items/stick.json", "{\"model\":\"base\"}");
        baseEntries.put("assets/minecraft/shaders/core/solid.fsh", "// base");
        baseEntries.put("assets/minecraft/post_effect/blur.json", "{\"passes\":[]}");
        baseEntries.put("assets/minecraft/textures/block/stone.png", "base-png");
        baseEntries.put("assets/minecraft/optifine/cem/cow.jem", "base-cem");
        writeZip(baseZip, baseEntries);

        // Overlay 1: server texture + items + post_effect pack (does NOT touch lang, font, sounds, cem)
        Path overlay1Zip = tempDir.resolve("overlay_server.zip");
        Map<String, String> overlay1Entries = new java.util.TreeMap<>();
        overlay1Entries.put("pack.mcmeta", "{\"pack\":{\"pack_format\":65}}");
        overlay1Entries.put("assets/minecraft/textures/block/stone.png", "server-png");
        overlay1Entries.put("assets/minecraft/items/stick.json", "{\"model\":\"server\"}");
        overlay1Entries.put("assets/minecraft/post_effect/blur.json", "{\"passes\":[\"server\"]}");
        writeZip(overlay1Zip, overlay1Entries);

        // Overlay 2: lang + font only pack (does NOT touch textures, models/items, shaders, sounds, cem)
        Path overlay2Dir = Files.createDirectories(tempDir.resolve("overlay_lang_font"));
        Files.writeString(overlay2Dir.resolve("pack.mcmeta"), "{}");
        Files.createDirectories(overlay2Dir.resolve("assets/minecraft/lang"));
        Files.writeString(overlay2Dir.resolve("assets/minecraft/lang/en_us.json"), "{\"a\":\"override\"}");
        Files.createDirectories(overlay2Dir.resolve("assets/minecraft/font"));
        Files.writeString(overlay2Dir.resolve("assets/minecraft/font/default.json"), "{\"providers\":[\"override\"]}");

        verifyDifferentialSwitch(baseZip, baseEntries, overlay1Zip, overlay1Entries);
        verifyDifferentialSwitch(baseZip, baseEntries, overlay2Dir, Map.of(
            "pack.mcmeta", "{}",
            "assets/minecraft/lang/en_us.json", "{\"a\":\"override\"}",
            "assets/minecraft/font/default.json", "{\"providers\":[\"override\"]}"
        ));
    }

    private static void verifyDifferentialSwitch(
            Path basePath,
            Map<String, String> baseEntries,
            Path overlayPath,
            Map<String, String> overlayEntries) {
        Map<String, Path> pathById = Map.of("base", basePath, "overlay", overlayPath);
        int diffMask = PackAssetMask.computeDiffMask(
            List.of("base"),
            List.of("base", "overlay"),
            id -> PackAssetMask.getMask(pathById.get(id))
        );

        PackAssetMask.beginPackSwitchReload(diffMask, PackAssetMask.getMask(overlayPath));
        PackAssetMask.onReloadStart();
        try {
            // Unmasked ground truth: full reload of [base, overlay]
            Map<String, String> unmasked = new java.util.TreeMap<>(baseEntries);
            unmasked.putAll(overlayEntries);

            // Masked simulation: for any domain marked skippable, keep base entries; otherwise reload from [base, overlay]
            Map<String, String> masked = new java.util.TreeMap<>();
            for (String path : unionKeys(baseEntries, overlayEntries)) {
                int domain = PackAssetMask.classifyEntryPath(path);
                boolean skipped = (domain != 0) && isDomainSkipped(domain);
                String value = skipped ? baseEntries.get(path) : unmasked.get(path);
                if (value != null) {
                    masked.put(path, value);
                }
            }

            assertEquals(unmasked, masked, "Masked reload diverged from unmasked reload for " + overlayPath.getFileName());
        } finally {
            PackAssetMask.endReload();
        }
    }

    private static boolean isDomainSkipped(int domainBits) {
        if ((domainBits & PackAssetMask.SOUNDS) != 0 && !PackAssetMask.shouldSkipSounds()) return false;
        if ((domainBits & PackAssetMask.LANG) != 0 && !PackAssetMask.shouldSkipLang()) return false;
        if ((domainBits & PackAssetMask.FONTS) != 0 && !PackAssetMask.shouldSkipFonts()) return false;
        if ((domainBits & PackAssetMask.MODELS_BLOCKSTATES) != 0 && !PackAssetMask.shouldSkipModelsBlockstates()) return false;
        if ((domainBits & PackAssetMask.SHADERS) != 0 && !PackAssetMask.shouldSkipShaders()) return false;
        if ((domainBits & PackAssetMask.CEM_RANDOM_ENTITIES) != 0 && !PackAssetMask.shouldSkipCemRandomEntities()) return false;
        if ((domainBits & PackAssetMask.TEXTURES) != 0 && !PackAssetMask.shouldSkipTextures()) return false;
        return true;
    }

    private static java.util.Set<String> unionKeys(Map<String, String> a, Map<String, String> b) {
        java.util.Set<String> keys = new java.util.TreeSet<>(a.keySet());
        keys.addAll(b.keySet());
        return keys;
    }

    private static void writeZip(Path zipPath, Map<String, String> entries) throws IOException {
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(zipPath))) {
            for (Map.Entry<String, String> e : entries.entrySet()) {
                zos.putNextEntry(new ZipEntry(e.getKey()));
                zos.write(e.getValue().getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
            }
        }
    }

    @Test
    public void testComputeDiffMaskAndLifecycle() {
        Map<String, Integer> masks = Map.of(
            "vanilla", PackAssetMask.ALL,
            "fabric", PackAssetMask.ALL,
            "file/pvp_textures.zip", 0,
            "file/custom_sounds.zip", PackAssetMask.SOUNDS,
            "file/custom_font.zip", PackAssetMask.FONTS
        );

        // Adding a texture-only pack above vanilla+fabric leaves diffMask == 0
        int diff1 = PackAssetMask.computeDiffMask(
            List.of("vanilla", "fabric"),
            List.of("vanilla", "fabric", "file/pvp_textures.zip"),
            masks::get
        );
        assertEquals(0, diff1);

        PackAssetMask.beginPackSwitchReload(diff1, 0);
        PackAssetMask.onReloadStart();
        assertTrue(PackAssetMask.shouldSkipSounds());
        assertTrue(PackAssetMask.shouldSkipLang());
        assertTrue(PackAssetMask.shouldSkipFonts());
        assertTrue(PackAssetMask.shouldSkipShaders());
        PackAssetMask.endReload();
        assertFalse(PackAssetMask.shouldSkipSounds());

        // Adding a sound pack sets only SOUNDS
        int diff2 = PackAssetMask.computeDiffMask(
            List.of("vanilla", "fabric", "file/pvp_textures.zip"),
            List.of("vanilla", "fabric", "file/pvp_textures.zip", "file/custom_sounds.zip"),
            masks::get
        );
        assertEquals(PackAssetMask.SOUNDS, diff2);

        PackAssetMask.beginPackSwitchReload(diff2, PackAssetMask.SOUNDS);
        PackAssetMask.onReloadStart();
        assertFalse(PackAssetMask.shouldSkipSounds());
        assertTrue(PackAssetMask.shouldSkipLang());
        assertTrue(PackAssetMask.shouldSkipFonts());
        assertTrue(PackAssetMask.shouldSkipShaders());
        PackAssetMask.endReload();

        // Reordering custom_font.zip and pvp_textures.zip sets FONTS
        int diff3 = PackAssetMask.computeDiffMask(
            List.of("vanilla", "fabric", "file/pvp_textures.zip", "file/custom_font.zip"),
            List.of("vanilla", "fabric", "file/custom_font.zip", "file/pvp_textures.zip"),
            masks::get
        );
        assertEquals(PackAssetMask.FONTS, diff3);
    }
}
