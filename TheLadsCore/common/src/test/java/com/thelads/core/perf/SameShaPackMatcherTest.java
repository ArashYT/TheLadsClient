package com.thelads.core.perf;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

final class SameShaPackMatcherTest {
    private static final String SHA_A = "0123456789abcdef0123456789abcdef01234567";
    private static final String SHA_A_UPPER = SHA_A.toUpperCase();
    private static final String SHA_B = "fedcba9876543210fedcba9876543210fedcba98";

    @AfterEach
    void restoreProps() {
        System.clearProperty(SameShaPackMatcher.ENABLED_PROP);
        System.clearProperty(SameShaPackMatcher.COALESCE_MS_PROP);
    }

    @Test
    void matchesIdenticalSinglePackCaseInsensitively() {
        var active = new SameShaPackMatcher.ActiveStack(List.of(SHA_A), Set.of("server/0"), Set.of("server/0"));
        assertTrue(SameShaPackMatcher.canSkipReload(active, List.of(SHA_A_UPPER), Set.of("vanilla", "server/0")));
    }

    @Test
    void rejectsDifferentOrderInMultiPackStack() {
        var active = new SameShaPackMatcher.ActiveStack(List.of(SHA_A, SHA_B), Set.of("server/0", "server/1"), Set.of("server/0", "server/1"));
        assertTrue(SameShaPackMatcher.canSkipReload(active, List.of(SHA_A, SHA_B), Set.of("vanilla", "server/0", "server/1")));
        assertFalse(SameShaPackMatcher.canSkipReload(active, List.of(SHA_B, SHA_A), Set.of("vanilla", "server/0", "server/1")));
    }

    @Test
    void rejectsNullBlankOrMalformedSha1() {
        var active = new SameShaPackMatcher.ActiveStack(List.of(SHA_A), Set.of("server/0"), Set.of("server/0"));
        assertFalse(SameShaPackMatcher.canSkipReload(active, Arrays.asList((String) null), Set.of("server/0")));
        assertFalse(SameShaPackMatcher.canSkipReload(active, List.of(""), Set.of("server/0")));
        assertFalse(SameShaPackMatcher.canSkipReload(active, List.of("not-a-sha1"), Set.of("server/0")));
        assertFalse(SameShaPackMatcher.canSkipReload(SameShaPackMatcher.ActiveStack.EMPTY, List.of(), Set.of("vanilla")));
    }

    @Test
    void rejectsWhenLiveResourceManagerDroppedThePack() {
        var active = new SameShaPackMatcher.ActiveStack(List.of(SHA_A), Set.of("server/0"), Set.of("server/1"));
        assertFalse(SameShaPackMatcher.canSkipReload(active, List.of(SHA_A), Set.of("vanilla")));
    }

    @Test
    void acceptsConfiguredPackIdsAfterManualF3TReload() {
        var active = new SameShaPackMatcher.ActiveStack(List.of(SHA_A), Set.of("server/0"), Set.of("server/1"));
        assertTrue(SameShaPackMatcher.canSkipReload(active, List.of(SHA_A), Set.of("vanilla", "server/1")));
    }

    @Test
    void respectsKillSwitchProperty() {
        var active = new SameShaPackMatcher.ActiveStack(List.of(SHA_A), Set.of("server/0"), Set.of("server/0"));
        System.setProperty(SameShaPackMatcher.ENABLED_PROP, "false");
        assertFalse(SameShaPackMatcher.isEnabled());
        assertFalse(SameShaPackMatcher.canSkipReload(active, List.of(SHA_A), Set.of("vanilla", "server/0")));
    }

    @Test
    void clampsCoalesceWindowProperty() {
        assertEquals(200_000_000L, SameShaPackMatcher.coalesceWindowNanos());
        System.setProperty(SameShaPackMatcher.COALESCE_MS_PROP, "0");
        assertEquals(0L, SameShaPackMatcher.coalesceWindowNanos());
        System.setProperty(SameShaPackMatcher.COALESCE_MS_PROP, "9999");
        assertEquals(500_000_000L, SameShaPackMatcher.coalesceWindowNanos());
        System.setProperty(SameShaPackMatcher.COALESCE_MS_PROP, "-5");
        assertEquals(0L, SameShaPackMatcher.coalesceWindowNanos());
    }

    @Test
    void unloadDeferralTimerFlushesOnlyMatchingGenerationWhileConnected() {
        var deferral = new SameShaPackMatcher.UnloadDeferral();
        assertEquals(-1, deferral.tryDefer(1_000L, 200_000_000L), "disconnected must never defer");

        deferral.setConnected(true);
        int gen1 = deferral.tryDefer(1_000L, 200_000_000L);
        assertTrue(gen1 > 0);
        assertTrue(deferral.isActive());
        assertEquals(0, deferral.tryDefer(50_000_000L, 200_000_000L), "still inside window");

        assertFalse(deferral.shouldFlushOnTimer(gen1 - 1), "stale generation must not flush");
        assertFalse(deferral.shouldFlushOnTimer(gen1 + 1), "future generation must not flush");
        assertTrue(deferral.shouldFlushOnTimer(gen1), "matching generation while connected must flush");

        // Subsequent triggerReloadIfNeeded must proceed with vanilla unload (not re-defer)
        assertEquals(-1, deferral.tryDefer(100_000_000L, 200_000_000L));
        assertFalse(deferral.isActive());
        assertFalse(deferral.shouldFlushOnTimer(gen1), "already-consumed generation must not flush again");
    }

    @Test
    void unloadDeferralInvalidatesPendingTimerOnNewPushOrDisconnect() {
        var deferral = new SameShaPackMatcher.UnloadDeferral();
        deferral.setConnected(true);

        int gen1 = deferral.tryDefer(1_000L, 200_000_000L);
        assertTrue(gen1 > 0);
        assertTrue(deferral.clearActive(), "simulating incoming pushPack cancels active deferral");
        assertFalse(deferral.shouldFlushOnTimer(gen1), "timer from cancelled deferral must be ignored");

        int gen2 = deferral.tryDefer(2_000L, 200_000_000L);
        assertTrue(gen2 > gen1);
        deferral.setConnected(false);
        assertFalse(deferral.isActive());
        assertFalse(deferral.shouldFlushOnTimer(gen2), "timer after disconnect must be ignored");
    }

    @Test
    void unloadDeferralProceedsWhenDeadlineElapsesBeforeTimer() {
        var deferral = new SameShaPackMatcher.UnloadDeferral();
        deferral.setConnected(true);

        int gen = deferral.tryDefer(10_000L, 200_000_000L);
        assertTrue(gen > 0);
        assertEquals(-1, deferral.tryDefer(10_000L + 200_000_000L, 200_000_000L));
        assertFalse(deferral.shouldFlushOnTimer(gen), "late timer after deadline elapsed must be ignored");
    }
}
