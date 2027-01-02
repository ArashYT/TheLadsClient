package com.thelads.core.v26_2.speed.join;

import com.thelads.core.perf.speed.SpeedFeature;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;

/**
 * Idea by vancevoj (Antimatter), own design: structures saved by old game versions are updated once and then read from
 * {@code .lads-speed/templates/<game and mods>} in the game folder. See {@link TemplateShelf} for when a file is trusted.
 */
public final class TemplateCache {
    private static final int DAYS_KEPT = 14;
    private static TemplateShelf shelf;

    private TemplateCache() {}

    /** The updated tag: from disk when proved, otherwise {@code game}'s, which is asked at most once. */
    public static CompoundTag update(CompoundTag input, int version, Supplier<CompoundTag> game) {
        TemplateShelf shelf = null;
        TemplateShelf.Found found = null;
        String key = null;
        if (SpeedFeature.JOIN_TEMPLATE_CACHE.on()) {
            try {
                if (version < SharedConstants.getCurrentVersion().dataVersion().version()) {
                    shelf = shelf();
                    key = TemplateShelf.key(input, version); // before the game may change the input
                    found = shelf.find(key);
                    if (found != null && found.state() == TemplateShelf.State.PROVED) return found.tag();
                }
            } catch (Throwable t) {
                SpeedFeature.fail(SpeedFeature.JOIN_TEMPLATE_CACHE, t);
                key = null;
            }
        }
        CompoundTag fresh = game.get();
        if (key != null) try {
            shelf.learn(key, found, fresh);
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.JOIN_TEMPLATE_CACHE, t);
        }
        return fresh;
    }

    private static synchronized TemplateShelf shelf() throws IOException {
        if (shelf == null) {
            Path root = FabricLoader.getInstance().getGameDir().resolve(".lads-speed").resolve("templates");
            Path own = Files.createDirectories(root.resolve(environment()));
            Files.setLastModifiedTime(own, FileTime.from(Instant.now()));
            removeOld(root, own);
            ThreadPoolExecutor writer = new ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), task -> {
                Thread thread = new Thread(task, "Lads structure cache");
                thread.setDaemon(true);
                thread.setPriority(Thread.MIN_PRIORITY);
                return thread;
            });
            writer.allowCoreThreadTimeOut(true);
            shelf = new TemplateShelf(own, writer);
        }
        return shelf;
    }

    /** Game version and every mod with its version: any of them may change how old data is updated. */
    private static String environment() {
        MessageDigest sha = TemplateShelf.sha256();
        sha.update((SharedConstants.getCurrentVersion().dataVersion() + "\n" + SharedConstants.getCurrentVersion().id()).getBytes(StandardCharsets.UTF_8));
        FabricLoader.getInstance().getAllMods().stream().map(ModContainer::getMetadata)
                .map(mod -> "\n" + mod.getId() + "@" + mod.getVersion().getFriendlyString()).sorted()
                .forEach(mod -> sha.update(mod.getBytes(StandardCharsets.UTF_8)));
        return HexFormat.of().formatHex(sha.digest(), 0, 16);
    }

    /** Folders of game and mod sets not started for two weeks. Only this cache's own files, and never through a link. */
    private static void removeOld(Path root, Path own) {
        Instant limit = Instant.now().minus(DAYS_KEPT, ChronoUnit.DAYS);
        try (DirectoryStream<Path> folders = Files.newDirectoryStream(root, "[0-9a-f]*")) {
            for (Path folder : folders) {
                if (folder.equals(own) || !folder.getFileName().toString().matches("[0-9a-f]{32}")) continue;
                if (!Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS) || !folder.toRealPath().equals(root.toRealPath().resolve(folder.getFileName()))) continue;
                if (Files.getLastModifiedTime(folder).toInstant().isAfter(limit)) continue;
                try (DirectoryStream<Path> files = Files.newDirectoryStream(folder, "*.{nbt,tmp}")) {
                    for (Path file : files) Files.deleteIfExists(file);
                }
                Files.deleteIfExists(folder);
            }
        } catch (IOException | RuntimeException ignored) { // another start will do
        }
    }
}
