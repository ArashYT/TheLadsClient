package com.thelads.core.perf;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Pure matching logic for skipping redundant server resource-pack reloads when a proxy server switch
 * re-pushes the exact same pack stack (same verified SHA-1s in the same order) that is already live
 * in {@code Minecraft.getResourceManager()}.
 *
 * <p>Kill switch: {@code -Dlads.sameShaPackSkip=false} (default enabled).
 * Optional unload-coalescing window: {@code -Dlads.sameShaPackCoalesceMs=<0..500>} (default 200 ms).
 */
public final class SameShaPackMatcher {
    public static final String ENABLED_PROP = "lads.sameShaPackSkip";
    public static final String COALESCE_MS_PROP = "lads.sameShaPackCoalesceMs";
    public static final long DEFAULT_COALESCE_MS = 200L;
    public static final long MAX_COALESCE_MS = 500L;

    private SameShaPackMatcher() {}

    /**
     * Snapshot of the server pack stack that is currently active in Minecraft's live {@code ResourceManager}.
     *
     * @param sha1s             Verified lowercase SHA-1 hex strings in pack load order (non-empty when active).
     * @param livePackIds       Pack IDs (e.g. {@code server/0}) currently loaded in the live {@code ResourceManager}.
     * @param configuredPackIds Pack IDs most recently configured into {@code DownloadedPackSource.packSource}
     *                          (may differ from {@code livePackIds} after a skipped reload; becomes live if the
     *                          player triggers {@code F3+T}).
     */
    public record ActiveStack(List<String> sha1s, Set<String> livePackIds, Set<String> configuredPackIds) {
        public static final ActiveStack EMPTY = new ActiveStack(List.of(), Set.of(), Set.of());

        public ActiveStack {
            sha1s = sha1s == null ? List.of() : List.copyOf(sha1s);
            livePackIds = livePackIds == null ? Set.of() : Set.copyOf(livePackIds);
            configuredPackIds = configuredPackIds == null ? Set.of() : Set.copyOf(configuredPackIds);
        }

        public ActiveStack withConfiguredPackIds(Set<String> newConfiguredPackIds) {
            return new ActiveStack(this.sha1s, this.livePackIds, newConfiguredPackIds);
        }
    }

    public static boolean isEnabled() {
        return !"false".equalsIgnoreCase(System.getProperty(ENABLED_PROP));
    }

    public static long coalesceWindowNanos() {
        String raw = System.getProperty(COALESCE_MS_PROP);
        long ms = DEFAULT_COALESCE_MS;
        if (raw != null && !raw.isBlank()) {
            try {
                ms = Long.parseLong(raw.trim());
            } catch (NumberFormatException ignored) {
                ms = DEFAULT_COALESCE_MS;
            }
        }
        if (ms < 0L) ms = 0L;
        if (ms > MAX_COALESCE_MS) ms = MAX_COALESCE_MS;
        return ms * 1_000_000L;
    }

    /**
     * Normalizes a SHA-1 hex string or returns {@code null} if null/blank/invalid.
     * Only genuine 40-hex-char SHA-1 hashes are accepted; unhashed packs never match.
     */
    public static String normalizeSha1(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        if (trimmed.length() != 40) return null;
        for (int i = 0; i < 40; i++) {
            char c = trimmed.charAt(i);
            boolean hex = (c >= '0' && c <= '9')
                || (c >= 'a' && c <= 'f')
                || (c >= 'A' && c <= 'F');
            if (!hex) return null;
        }
        return trimmed.toLowerCase(Locale.ROOT);
    }

    /**
     * Returns {@code true} only when:
     * <ol>
     *   <li>the optimization is enabled via {@link #isEnabled()},</li>
     *   <li>{@code active} has a non-empty stack of valid SHA-1s,</li>
     *   <li>{@code requestedSha1s} has the exact same length and matching valid SHA-1s in the same order, and</li>
     *   <li>every pack ID of either {@code active.livePackIds()} or {@code active.configuredPackIds()} is
     *       present in {@code currentResourceManagerPackIds} (confirming the pack is genuinely loaded right now).</li>
     * </ol>
     */
    public static boolean canSkipReload(ActiveStack active, List<String> requestedSha1s, Set<String> currentResourceManagerPackIds) {
        if (!isEnabled()) return false;
        if (active == null || requestedSha1s == null || currentResourceManagerPackIds == null) return false;
        List<String> activeSha1s = active.sha1s();
        if (activeSha1s.isEmpty() || activeSha1s.size() != requestedSha1s.size()) return false;

        for (int i = 0; i < activeSha1s.size(); i++) {
            String a = normalizeSha1(activeSha1s.get(i));
            String b = normalizeSha1(requestedSha1s.get(i));
            if (a == null || b == null || !a.equals(b)) return false;
        }

        boolean livePresent = !active.livePackIds().isEmpty()
            && currentResourceManagerPackIds.containsAll(active.livePackIds());
        boolean configuredPresent = !active.configuredPackIds().isEmpty()
            && currentResourceManagerPackIds.containsAll(active.configuredPackIds());
        return livePresent || configuredPresent;
    }

    /**
     * Thread-safe state machine coordinating brief unload-only coalescing across proxy switches.
     * Mutated on the Minecraft client thread; delayed timers marshal back onto the client thread
     * via {@code Minecraft.getInstance().execute(...)} and re-validate with
     * {@link #shouldFlushOnTimer(int)} before invoking {@code ServerPackManager.registerForUpdate()}.
     */
    public static final class UnloadDeferral {
        private volatile boolean connected;
        private volatile boolean active;
        private volatile boolean timerExpired;
        private volatile long deadlineNanos;
        private volatile int generation;

        public boolean isConnected() {
            return this.connected;
        }

        public boolean isActive() {
            return this.active;
        }

        public void setConnected(boolean connected) {
            this.connected = connected;
            if (!connected) {
                this.active = false;
                this.timerExpired = false;
                this.deadlineNanos = 0L;
                this.generation++;
            }
        }

        /**
         * Cancels any active deferral and invalidates pending timers.
         *
         * @return {@code true} if a deferral was active before clearing.
         */
        public boolean clearActive() {
            boolean wasActive = this.active;
            this.active = false;
            this.timerExpired = false;
            this.deadlineNanos = 0L;
            this.generation++;
            return wasActive;
        }

        /**
         * Evaluates whether an unload-only transition should be deferred at {@code nowNanos}.
         *
         * @return {@code > 0} newly scheduled generation token (caller must schedule timer);
         *         {@code 0} still within an already-scheduled window (cancel reload, no new timer);
         *         {@code -1} do not defer (proceed with vanilla unload).
         */
        public int tryDefer(long nowNanos, long windowNanos) {
            if (!this.connected || windowNanos <= 0L) {
                this.active = false;
                this.timerExpired = false;
                this.deadlineNanos = 0L;
                return -1;
            }
            if (this.timerExpired) {
                this.active = false;
                this.timerExpired = false;
                this.deadlineNanos = 0L;
                this.generation++;
                return -1;
            }
            if (!this.active) {
                this.active = true;
                this.deadlineNanos = nowNanos + windowNanos;
                int next = this.generation + 1;
                if (next <= 0) {
                    next = 1;
                }
                this.generation = next;
                return next;
            }
            if ((nowNanos - this.deadlineNanos) < 0L) {
                return 0;
            }
            this.active = false;
            this.deadlineNanos = 0L;
            this.generation++;
            return -1;
        }

        /**
         * Client-thread guard invoked when a delayed timer fires for {@code scheduledGen}.
         * Returns {@code true} only if still connected, a deferral is still active, and
         * {@code scheduledGen} matches the current generation; marks the deferral expired
         * so the subsequent {@code triggerReloadIfNeeded()} proceeds with vanilla unload.
         */
        public boolean shouldFlushOnTimer(int scheduledGen) {
            if (!this.connected || !this.active || scheduledGen <= 0 || this.generation != scheduledGen) {
                return false;
            }
            this.timerExpired = true;
            return true;
        }
    }
}
