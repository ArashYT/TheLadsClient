// Derived from quick-pack 1.4.0 by Drex (commit b80dac1, MIT); see META-INF/lads-sources/quickpack/LICENSE.
package com.thelads.core.v1_21_11.embedded.quickpack;

import com.thelads.core.perf.ZipCentralDirIndex;
import com.thelads.core.v1_21_11.embedded.quickpack.mixin.FilePackResourcesAccessor;
import com.thelads.core.v1_21_11.embedded.quickpack.mixin.SharedZipFileAccessAccessor;
import java.io.File;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipFile;
import net.minecraft.server.packs.FilePackResources;
import net.minecraft.server.packs.PackResources;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Indexes a pack zip once using {@link ZipCentralDirIndex} (stat-validated persistent cache,
 * {@code indexOf('/')} parsing with no regex {@code split()}, sorted array range lookup, and
 * O(1) negative {@code getResource} rejection).
 */
public class QuickPack {
    public static final String MOD_ID = "quick-pack";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    private static final boolean QA = Boolean.getBoolean("thelads.verifyAutoWorld");

    public static void initializeFileTrees(FilePackResources.SharedZipFileAccess zipFileAccess, List<PackResources> packList) {
        if (!ZipCentralDirIndex.isEnabled()) {
            return;
        }
        SharedZipFileAccessAccessor access = (SharedZipFileAccessAccessor) zipFileAccess;
        ZipFile zipFile = access.invokeGetOrCreateZipFile();
        if (zipFile == null) {
            return;
        }
        Map<String, PackResources> packsByPrefix = new HashMap<>();
        for (PackResources packResource : packList) {
            if (packResource instanceof FilePackResourcesAccessor accessor) {
                packsByPrefix.put(accessor.getPrefix(), packResource);
            } else {
                LOGGER.warn("Non-file pack {} in pack list, ignoring", packResource);
            }
        }
        if (packsByPrefix.isEmpty()) {
            return;
        }

        File file = access.getFile();
        Path zipPath = file != null ? file.toPath() : null;
        ZipCentralDirIndex index = ZipCentralDirIndex.getOrBuild(
                zipPath,
                zipFile,
                packsByPrefix.keySet(),
                badNs -> FilePackResourcesAccessor.getLOGGER()
                        .warn("Non [a-z0-9_.-] character in namespace {} in pack {}, ignoring", badNs, zipFile));
        if (index == null) {
            return;
        }

        if (QA) {
            LOGGER.info("quick-pack: indexed {} files of {}", index.indexedFileCount(), zipFile.getName());
        }
        packsByPrefix.forEach((prefix, packResource) ->
                ((IFilePackResources) packResource).quick_pack$initializeIndex(index, prefix));
    }
}
