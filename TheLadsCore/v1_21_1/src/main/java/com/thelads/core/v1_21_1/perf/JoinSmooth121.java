package com.thelads.core.v1_21_1.perf;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Coordinates client-side visual/audio pacing during the first 20 seconds after joining a world or
 * changing dimensions so heavy modpacks (such as Sunflower MC) settle smoothly without main-thread
 * stutter bursts from map chunk scanning, light-queue flushes, and ambient OGG decoding.
 *
 * <p>Purely client-side visual/audio pacing; never alters packets, inputs, or server-observable state.
 *
 * <p>Kill switch: {@code -Dlads.joinSmooth=false} (default enabled).
 * Optional overrides: {@code -Dlads.joinSmoothMs=<0..60000>} (default 20000),
 * {@code -Dlads.joinSoundDeferMs=<0..20000>} (default 8000), {@code -Dlads.logJoinSmooth=true}.
 */
public final class JoinSmooth121 {
    private static final Logger LOGGER = LoggerFactory.getLogger("TheLadsCore");
    private static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("lads.joinSmooth"));
    private static final boolean LOG = Boolean.getBoolean("lads.logJoinSmooth");
    private static final long WINDOW_NANOS = parseMs("lads.joinSmoothMs", 20_000L, 60_000L) * 1_000_000L;
    private static final long SOUND_DEFER_NANOS = parseMs("lads.joinSoundDeferMs", 8_000L, 20_000L) * 1_000_000L;

    /** Xaero World Map steady-state interval (4 ms = 250 Hz) and join-window interval (50 ms = 20 Hz). */
    public static final long XAERO_STEADY_NANOS = 4_000_000L;
    public static final long XAERO_JOIN_NANOS = 50_000_000L;
    /** Join-window cap for budgeted light-queue draining when backlog >= 1000 (4 ms, floor 40, hard flush >= 16000). */
    public static final long JOIN_LIGHT_BUDGET_NANOS = 4_000_000L;
    public static final int JOIN_LIGHT_MIN_FLOOR = 40;
    public static final int JOIN_LIGHT_HARD_CAP = 16_000;

    private static final AtomicBoolean LOGGED_ONCE = new AtomicBoolean(false);
    private static final AtomicInteger GENERATION = new AtomicInteger(0);
    private static volatile long joinUntilNanos;
    private static volatile long soundDeferUntilNanos;

    private JoinSmooth121() {}

    public static boolean isEnabled() {
        return ENABLED && WINDOW_NANOS > 0L;
    }

    public static void onWorldJoin(String reason) {
        if (!isEnabled()) return;
        long now = System.nanoTime();
        joinUntilNanos = now + WINDOW_NANOS;
        soundDeferUntilNanos = SOUND_DEFER_NANOS > 0L ? now + SOUND_DEFER_NANOS : 0L;
        int gen = GENERATION.incrementAndGet();
        if (LOG || LOGGED_ONCE.compareAndSet(false, true)) {
            LOGGER.info(
                "[Lads] Join smoothness active (reason={}, gen={}, window={}ms, soundDefer={}ms, kill switch: -Dlads.joinSmooth=false)",
                reason, gen, WINDOW_NANOS / 1_000_000L, SOUND_DEFER_NANOS / 1_000_000L
            );
        }
    }

    public static void onWorldLeave() {
        joinUntilNanos = 0L;
        soundDeferUntilNanos = 0L;
    }

    public static int generation() {
        return GENERATION.get();
    }

    public static boolean inJoinWindow() {
        long until = joinUntilNanos;
        return ENABLED && until != 0L && (System.nanoTime() - until) < 0L;
    }

    public static boolean inSoundDeferWindow() {
        long until = soundDeferUntilNanos;
        return ENABLED && until != 0L && (System.nanoTime() - until) < 0L;
    }

    public static long xaeroWorldMapIntervalNanos() {
        return inJoinWindow() ? XAERO_JOIN_NANOS : XAERO_STEADY_NANOS;
    }

    public static long xaeroMinimapIntervalNanos() {
        return inJoinWindow() ? XAERO_JOIN_NANOS : 0L;
    }

    private static long parseMs(String prop, long defMs, long maxMs) {
        String raw = System.getProperty(prop);
        if (raw == null || raw.isBlank()) return defMs;
        try {
            long parsed = Long.parseLong(raw.trim());
            if (parsed < 0L) return 0L;
            return Math.min(parsed, maxMs);
        } catch (NumberFormatException ignored) {
            return defMs;
        }
    }
}
