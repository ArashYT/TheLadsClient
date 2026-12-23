package com.thelads.core.v1_21_11.mixin;

import com.thelads.core.perf.ZipCentralDirIndex;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.SharedConstants;
import net.minecraft.util.FileUtil;
import org.apache.commons.lang3.StringUtils;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Single-pass in-memory directory index for unzipped {@link PathPackResources} packs (B13 / R7).
 *
 * <p>Avoids repeated NTFS {@code Files.find} directory walks and {@code Files.exists} syscalls
 * during a reload. The index is scoped to the lifetime of the open {@code PathPackResources}
 * instance and cleared on {@link #close()}, so every fresh reload sees live disk contents.
 *
 * <p>Kill switch: {@code -Dlads.zipIndexCache=false}.
 */
@Mixin(PathPackResources.class)
public abstract class PathPackResourcesMixin12111 {
    @Shadow @org.spongepowered.asm.mixin.Final
    private Path root;

    @Unique
    private Map<PackType, PathTypeIndex> lads$typeIndexes;

    @Inject(method = "getNamespaces(Lnet/minecraft/server/packs/PackType;)Ljava/util/Set;", at = @At("HEAD"), cancellable = true)
    private void ladsFastGetNamespaces(PackType type, CallbackInfoReturnable<Set<String>> cir) {
        if (!ZipCentralDirIndex.isEnabled()) {
            return;
        }
        PathTypeIndex idx = lads$getOrBuildIndex(type);
        if (idx != null) {
            cir.setReturnValue(idx.namespaces);
        }
    }

    @Inject(
        method = "getResource(Lnet/minecraft/server/packs/PackType;Lnet/minecraft/resources/Identifier;)Lnet/minecraft/server/packs/resources/IoSupplier;",
        at = @At("HEAD"),
        cancellable = true
    )
    private void ladsFastGetResource(PackType type, Identifier id, CallbackInfoReturnable<IoSupplier<InputStream>> cir) {
        if (!ZipCentralDirIndex.isEnabled()) {
            return;
        }
        PathTypeIndex idx = lads$getOrBuildIndex(type);
        if (idx == null) {
            return;
        }
        Path file = idx.filesByKey.get(id.getNamespace() + ":" + id.getPath());
        if (file == null) {
            cir.setReturnValue(null);
            return;
        }
        if (PathPackResources.validatePath(file)) {
            cir.setReturnValue(IoSupplier.create(file));
        } else {
            cir.setReturnValue(null);
        }
    }

    @Inject(
        method = "listResources(Lnet/minecraft/server/packs/PackType;Ljava/lang/String;Ljava/lang/String;Lnet/minecraft/server/packs/PackResources$ResourceOutput;)V",
        at = @At("HEAD"),
        cancellable = true
    )
    private void ladsFastListResources(
            PackType type,
            String namespace,
            String directory,
            PackResources.ResourceOutput output,
            CallbackInfo ci) {
        if (!ZipCentralDirIndex.isEnabled()) {
            return;
        }
        var decomposed = FileUtil.decomposePath(directory);
        if (decomposed.isError()) {
            return; // Let vanilla log the exact error message
        }
        PathTypeIndex idx = lads$getOrBuildIndex(type);
        if (idx == null) {
            return;
        }
        List<IndexedFile> entries = idx.entriesByNamespace.get(namespace);
        if (entries == null || entries.isEmpty()) {
            ci.cancel();
            return;
        }
        List<String> parts = decomposed.getOrThrow();
        String prefix = parts.isEmpty() ? "" : String.join("/", parts) + "/";
        for (int i = 0; i < entries.size(); i++) {
            IndexedFile f = entries.get(i);
            if (prefix.isEmpty() || f.relPath.startsWith(prefix)) {
                if (f.id != null) {
                    output.accept(f.id, IoSupplier.create(f.file));
                }
            }
        }
        ci.cancel();
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void ladsClearIndexOnClose(CallbackInfo ci) {
        this.lads$typeIndexes = null;
    }

    @Unique
    private PathTypeIndex lads$getOrBuildIndex(PackType type) {
        Map<PackType, PathTypeIndex> map = this.lads$typeIndexes;
        if (map != null) {
            PathTypeIndex cached = map.get(type);
            if (cached != null) {
                return cached;
            }
        }
        PathTypeIndex built = lads$scanTopDir(this.root.resolve(type.getDirectory()));
        if (built == null) {
            return null;
        }
        synchronized (this) {
            if (this.lads$typeIndexes == null) {
                this.lads$typeIndexes = new EnumMap<>(PackType.class);
            }
            this.lads$typeIndexes.putIfAbsent(type, built);
            return this.lads$typeIndexes.get(type);
        }
    }

    @Unique
    private static PathTypeIndex lads$scanTopDir(Path topDir) {
        Set<String> namespaces = new HashSet<>();
        Map<String, Path> filesByKey = new HashMap<>();
        Map<String, List<IndexedFile>> entriesByNamespace = new HashMap<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(topDir)) {
            for (Path nsDir : stream) {
                if (!Files.isDirectory(nsDir)) {
                    continue;
                }
                String ns = nsDir.getFileName().toString();
                if (!Identifier.isValidNamespace(ns)) {
                    continue;
                }
                namespaces.add(ns);
                List<IndexedFile> nsFiles = new ArrayList<>();
                Files.walkFileTree(nsDir, new SimpleFileVisitor<Path>() {
                    @Override
                    public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                        if (!attrs.isRegularFile()) {
                            return FileVisitResult.CONTINUE;
                        }
                        if (SharedConstants.IS_RUNNING_IN_IDE
                                && StringUtils.equalsIgnoreCase(file.getFileName().toString(), ".ds_store")) {
                            return FileVisitResult.CONTINUE;
                        }
                        Path rel = nsDir.relativize(file);
                        StringBuilder sb = new StringBuilder();
                        for (int i = 0; i < rel.getNameCount(); i++) {
                            if (i > 0) {
                                sb.append('/');
                            }
                            sb.append(rel.getName(i).toString());
                        }
                        String relPath = sb.toString();
                        filesByKey.put(ns + ":" + relPath, file);
                        nsFiles.add(new IndexedFile(relPath, Identifier.tryBuild(ns, relPath), file));
                        return FileVisitResult.CONTINUE;
                    }
                });
                nsFiles.sort(Comparator.comparing(f -> f.relPath));
                entriesByNamespace.put(ns, nsFiles);
            }
        } catch (NoSuchFileException | NotDirectoryException ignored) {
            return PathTypeIndex.EMPTY;
        } catch (IOException ignored) {
            return null; // Fall back to vanilla logging/handling
        }
        return new PathTypeIndex(
                Collections.unmodifiableSet(namespaces),
                filesByKey,
                entriesByNamespace);
    }

    @Unique
    private record IndexedFile(String relPath, Identifier id, Path file) {}

    @Unique
    private static final class PathTypeIndex {
        static final PathTypeIndex EMPTY = new PathTypeIndex(Set.of(), Map.of(), Map.of());

        final Set<String> namespaces;
        final Map<String, Path> filesByKey;
        final Map<String, List<IndexedFile>> entriesByNamespace;

        PathTypeIndex(
                Set<String> namespaces,
                Map<String, Path> filesByKey,
                Map<String, List<IndexedFile>> entriesByNamespace) {
            this.namespaces = namespaces;
            this.filesByKey = filesByKey;
            this.entriesByNamespace = entriesByNamespace;
        }
    }
}
