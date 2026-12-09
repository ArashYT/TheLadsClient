package com.thelads.core.v26_2.feature.packs.mixin;

import com.google.common.hash.HashCode;
import com.thelads.core.perf.SameShaPackMatcher;
import com.thelads.core.v26_2.feature.packs.SameShaPackBridge;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.resources.server.ServerPackManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Supports same-SHA-1 server resource-pack reload short-circuiting across proxy server switches:
 * <ul>
 *   <li>Cross-UUID cache seeding: if a proxy backend pushes the same SHA-1 under a different UUID
 *       while an already-active pack with that SHA-1 is on disk, copies/hard-links the cached file
 *       to {@code <cacheDir>/<newUuid>/<sha1>} before vanilla's {@code DownloadQueue} runs so vanilla
 *       verifies the hash locally (still emitting the exact vanilla {@code DOWNLOADED} packet).</li>
 *   <li>Short unload-only coalescing (200 ms default): when a proxy sends {@code popPack}/{@code popAll}
 *       shortly before the next backend's {@code pushPack}, briefly defers an unload-only reload while
 *       connected so the incoming push can pair with the still-active pack. Immediately flushed on
 *       disconnect or local world switch.</li>
 * </ul>
 * Kill switch: {@code -Dlads.sameShaPackSkip=false}.
 */
@Mixin(ServerPackManager.class)
public abstract class ServerPackManagerMixin implements SameShaPackBridge.ManagerControl {
    @Shadow @Final private List<?> packs;
    @Shadow private void registerForUpdate() { throw new AssertionError(); }

    @Unique private boolean lads$connected;
    @Unique private long lads$deferDeadlineNanos;
    @Unique private int lads$deferGen;

    @Override
    public String lads$getVerifiedSha1(UUID id, Path path) {
        if (id == null || path == null) return null;
        for (int i = this.packs.size() - 1; i >= 0; i--) {
            Object raw = this.packs.get(i);
            if (!(raw instanceof SameShaPackBridge.PackDataView data)) continue;
            if (!id.equals(data.lads$id())) continue;
            if (!"DONE".equals(data.lads$downloadStatusName())) continue;
            Path dataPath = data.lads$path();
            if (dataPath == null || !dataPath.equals(path)) continue;
            HashCode hash = data.lads$hash();
            if (hash == null) continue;
            String sha1 = SameShaPackMatcher.normalizeSha1(hash.toString());
            if (sha1 != null) return sha1;
        }
        return null;
    }

    @Override
    public void lads$setConnected(boolean connected) {
        this.lads$connected = connected;
        if (!connected) {
            this.lads$deferDeadlineNanos = 0L;
            this.lads$deferGen++;
        }
    }

    @Override
    public void lads$flushDeferredUnload() {
        if (this.lads$deferDeadlineNanos != 0L) {
            this.lads$deferDeadlineNanos = 0L;
            this.lads$deferGen++;
            this.registerForUpdate();
        }
    }

    @Inject(method = "updateDownloads", at = @At("HEAD"))
    private void lads$seedCrossUuidCache(CallbackInfoReturnable<Boolean> cir) {
        if (!SameShaPackMatcher.isEnabled()) return;
        for (Object rawReq : this.packs) {
            if (!(rawReq instanceof SameShaPackBridge.PackDataView req)) continue;
            if (req.lads$isRemoved() || !req.lads$promptAccepted()) continue;
            if (!"REQUESTED".equals(req.lads$downloadStatusName())) continue;
            HashCode reqHash = req.lads$hash();
            if (reqHash == null) continue;
            String reqSha1 = SameShaPackMatcher.normalizeSha1(reqHash.toString());
            if (reqSha1 == null) continue;

            for (Object rawExisting : this.packs) {
                if (rawExisting == rawReq) continue;
                if (!(rawExisting instanceof SameShaPackBridge.PackDataView existing)) continue;
                if (!"DONE".equals(existing.lads$downloadStatusName())) continue;
                HashCode existingHash = existing.lads$hash();
                Path existingPath = existing.lads$path();
                if (existingHash == null || existingPath == null) continue;
                if (!reqSha1.equals(SameShaPackMatcher.normalizeSha1(existingHash.toString()))) continue;
                if (req.lads$id().equals(existing.lads$id())) break;
                lads$trySeedCacheEntry(existing.lads$id(), existingPath, req.lads$id(), reqHash.toString());
                break;
            }
        }
    }

    @Unique
    private static void lads$trySeedCacheEntry(UUID existingId, Path existingPath, UUID newId, String hashStr) {
        try {
            if (!Files.isRegularFile(existingPath)) return;
            Path uuidDir = existingPath.getParent();
            if (uuidDir == null || uuidDir.getFileName() == null) return;
            if (!existingId.toString().equals(uuidDir.getFileName().toString())) return;
            Path cacheDir = uuidDir.getParent();
            if (cacheDir == null) return;
            Path target = cacheDir.resolve(newId.toString()).resolve(hashStr);
            if (Files.exists(target)) return;
            Files.createDirectories(target.getParent());
            try {
                Files.createLink(target, existingPath);
            } catch (Exception linkFailed) {
                Files.copy(existingPath, target);
            }
        } catch (Exception ignored) {
            // Fall back cleanly to vanilla HTTP download.
        }
    }

    @Inject(method = "triggerReloadIfNeeded", at = @At("HEAD"), cancellable = true)
    private void lads$coalesceBriefUnload(CallbackInfo ci) {
        if (!SameShaPackMatcher.isEnabled() || !this.lads$connected) {
            this.lads$deferDeadlineNanos = 0L;
            return;
        }
        long windowNanos = SameShaPackMatcher.coalesceWindowNanos();
        if (windowNanos <= 0L) {
            this.lads$deferDeadlineNanos = 0L;
            return;
        }

        int toLoadCount = 0;
        int toUnloadCount = 0;
        for (Object raw : this.packs) {
            if (!(raw instanceof SameShaPackBridge.PackDataView data)) continue;
            String act = data.lads$activationStatusName();
            if ("PENDING".equals(act)) {
                return;
            }
            boolean shouldBeActive = data.lads$promptAccepted()
                && "DONE".equals(data.lads$downloadStatusName())
                && !data.lads$isRemoved();
            if (shouldBeActive && "INACTIVE".equals(act)) {
                toLoadCount++;
            } else if ("ACTIVE".equals(act) && !shouldBeActive) {
                toUnloadCount++;
            }
        }

        if (toLoadCount > 0 || toUnloadCount == 0) {
            // Either a new pack is ready to load (possibly replacing the unloading pack!) or nothing changed.
            this.lads$deferDeadlineNanos = 0L;
            this.lads$deferGen++;
            return;
        }

        long now = System.nanoTime();
        if (this.lads$deferDeadlineNanos == 0L) {
            this.lads$deferDeadlineNanos = now + windowNanos;
            final int gen = ++this.lads$deferGen;
            long delayMs = Math.max(1L, TimeUnit.NANOSECONDS.toMillis(windowNanos) + 5L);
            CompletableFuture.delayedExecutor(delayMs, TimeUnit.MILLISECONDS).execute(() -> {
                if (this.lads$deferGen == gen) {
                    this.registerForUpdate();
                }
            });
            ci.cancel();
            return;
        }

        if (now < this.lads$deferDeadlineNanos) {
            ci.cancel();
            return;
        }

        // Window elapsed without a matching pushPack: proceed with vanilla unload.
        this.lads$deferDeadlineNanos = 0L;
        this.lads$deferGen++;
    }
}
