package com.thelads.core.v1_21_1.feature.packs;

import com.mojang.blaze3d.platform.NativeImage;
import com.thelads.core.v1_21_1.feature.packs.mixin.SpriteContentsAccessor121;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Port of 26.x parallel mipmap generation to 1.21.1: parallelizes per-sprite {@code increaseMipLevel}
 * in {@code SpriteLoader.stitch} across the resource-reload executor. Each sprite writes only its own
 * {@code SpriteContents.byMipLevel}, producing byte-identical output to vanilla while spreading heavy
 * modded atlas mipmap work across cores.
 *
 * <p>Kill switch: {@code -Dlads.parallelMipmaps=false}.
 * QA verification probe: {@code -Dlads.verifyMipmapHash=true} logs per-atlas SHA-256 over every
 * generated mip image so parallel vs serial outputs can be proved byte-identical.
 */
public final class ParallelMipmaps121 {
    private static final Logger LOGGER = LoggerFactory.getLogger("TheLadsCore");
    private static final int MIN_PARALLEL_SPRITES = 16;
    private static final AtomicBoolean LOGGED_STATE = new AtomicBoolean(false);

    private ParallelMipmaps121() {}

    public static boolean isEnabled() {
        boolean on = !"false".equalsIgnoreCase(System.getProperty("lads.parallelMipmaps"))
                && !"false".equalsIgnoreCase(System.getProperty("lads.parallelmipmaps"));
        if (LOGGED_STATE.compareAndSet(false, true)) {
            if (on) {
                LOGGER.info("[Lads] parallel mipmaps active (kill switch: -Dlads.parallelMipmaps=false)");
            } else {
                LOGGER.info("[Lads] parallel mipmaps disabled via -Dlads.parallelMipmaps=false");
            }
        }
        return on;
    }

    public static boolean isVerifyHashEnabled() {
        return Boolean.getBoolean("lads.verifyMipmapHash");
    }

    public static boolean shouldIntercept() {
        return isEnabled() || isVerifyHashEnabled();
    }

    public static CompletableFuture<Void> scheduleMipmaps(
            ResourceLocation atlasLocation,
            Map<ResourceLocation, TextureAtlasSprite> result,
            int mipLevel,
            Executor executor) {
        final boolean verify = isVerifyHashEnabled();
        final boolean parallel = isEnabled() && mipLevel > 0 && result.size() > MIN_PARALLEL_SPRITES;
        final long startNs = verify ? System.nanoTime() : 0L;

        CompletableFuture<Void> future;
        if (!parallel) {
            future = CompletableFuture.runAsync(
                    () -> result.values().forEach(sprite -> sprite.contents().increaseMipLevel(mipLevel)),
                    executor);
        } else {
            List<SpriteContents> sprites = new ArrayList<>(result.size());
            for (TextureAtlasSprite sprite : result.values()) {
                if (sprite != null && sprite.contents() != null) {
                    sprites.add(sprite.contents());
                }
            }
            int count = sprites.size();
            int taskCount = Math.min(Math.max(2, Runtime.getRuntime().availableProcessors() * 2), count);
            CompletableFuture<?>[] tasks = new CompletableFuture<?>[taskCount];
            for (int t = 0; t < taskCount; t++) {
                final int worker = t;
                tasks[t] = CompletableFuture.runAsync(() -> {
                    for (int i = worker; i < count; i += taskCount) {
                        sprites.get(i).increaseMipLevel(mipLevel);
                    }
                }, executor);
            }
            future = CompletableFuture.allOf(tasks);
        }

        if (!verify) {
            return future;
        }
        final String mode = parallel ? "parallel" : "serial";
        return future.thenRun(() -> {
            long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
            String sha256 = hashAtlasMipmaps(result);
            LOGGER.info(
                    "[Lads] PERF-PROBE parallelMipmaps atlas={} mode={} sprites={} mipLevel={} ms={} sha256={}",
                    atlasLocation, mode, result.size(), mipLevel, elapsedMs, sha256);
        });
    }

    private static String hashAtlasMipmaps(Map<ResourceLocation, TextureAtlasSprite> result) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            List<Map.Entry<ResourceLocation, TextureAtlasSprite>> sorted = new ArrayList<>(result.entrySet());
            sorted.sort(Comparator.comparing(e -> e.getKey().toString()));
            byte[] intBuf = new byte[4];
            for (Map.Entry<ResourceLocation, TextureAtlasSprite> entry : sorted) {
                md.update(entry.getKey().toString().getBytes(StandardCharsets.UTF_8));
                SpriteContents contents = entry.getValue().contents();
                NativeImage[] levels = ((SpriteContentsAccessor121) (Object) contents).lads$getByMipLevel();
                putInt(md, intBuf, levels == null ? -1 : levels.length);
                if (levels == null) continue;
                for (NativeImage img : levels) {
                    if (img == null) {
                        putInt(md, intBuf, -1);
                        continue;
                    }
                    try {
                        int w = img.getWidth();
                        int h = img.getHeight();
                        putInt(md, intBuf, w);
                        putInt(md, intBuf, h);
                        putInt(md, intBuf, img.format().ordinal());
                        for (int y = 0; y < h; y++) {
                            for (int x = 0; x < w; x++) {
                                putInt(md, intBuf, img.getPixelRGBA(x, y));
                            }
                        }
                    } catch (IllegalStateException closed) {
                        putInt(md, intBuf, -1);
                    }
                }
            }
            byte[] digest = md.digest();
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(Character.forDigit((b >>> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            return "error:" + e.getMessage();
        }
    }

    private static void putInt(MessageDigest md, byte[] buf, int v) {
        buf[0] = (byte) (v >>> 24);
        buf[1] = (byte) (v >>> 16);
        buf[2] = (byte) (v >>> 8);
        buf[3] = (byte) v;
        md.update(buf);
    }
}
