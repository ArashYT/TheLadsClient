package com.thelads.core.v1_21_11.feature.packs;

import com.google.common.hash.HashCode;
import java.nio.file.Path;
import java.util.UUID;

/**
 * Internal bridge interfaces linking {@code ServerPackManager}, {@code ServerPackData}, and
 * {@code DownloadedPackSource} mixins for same-SHA-1 server resource pack reload short-circuiting.
 */
public final class SameShaPackBridge {
    private SameShaPackBridge() {}

    public interface PackDataView {
        UUID lads$id();
        HashCode lads$hash();
        Path lads$path();
        boolean lads$promptAccepted();
        boolean lads$isRemoved();
        String lads$downloadStatusName();
        String lads$activationStatusName();
    }

    public interface ManagerControl {
        /**
         * Returns the normalized 40-char SHA-1 hex string for a pack that has completed vanilla's
         * {@code DownloadQueue} verification ({@code downloadStatus == DONE}) at {@code path},
         * or {@code null} if unhashed / not found / path mismatch.
         */
        String lads$getVerifiedSha1(UUID id, Path path);

        /** Marks whether the client is currently controlled by a remote server connection. */
        void lads$setConnected(boolean connected);

        /** Cancels any pending unload-only deferral and flushes immediately (e.g. on disconnect). */
        void lads$flushDeferredUnload();
    }
}
