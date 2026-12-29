package com.thelads.core.perf;

import java.util.Deque;
import java.util.function.LongSupplier;

/**
 * Time-budgeted pacing for {@code ClientLevel.pollLightUpdates} (client-internal only).
 *
 * <p>Vanilla drains {@code size < 1000 ? Math.max(10, size / 10) : size} queued light runnables per
 * frame. Below 1000 queued updates, vanilla only drains 10% per frame so fast chunk streams stay
 * behind for many frames. This helper always runs at least vanilla's floor (10 updates) and keeps
 * draining up to {@code size} while within a bounded nanosecond frame budget (default 2.5 ms).
 * At {@code size >= 1000} it preserves vanilla's full drain so extreme backlogs cannot grow unbounded.
 *
 * <p>Kill switch: {@code -Dlads.budgetedLightPoll=false} (default enabled).
 * Optional budget override: {@code -Dlads.lightPollBudgetMs=<0.5..8.0>} (default {@code 2.5}).
 */
public final class LightPollBudget {
    public static final String ENABLED_PROP = "lads.budgetedLightPoll";
    public static final String BUDGET_MS_PROP = "lads.lightPollBudgetMs";
    public static final int VANILLA_FLUSH_THRESHOLD = 1000;
    public static final int MIN_UPDATES_PER_POLL = 10;
    public static final long DEFAULT_BUDGET_NANOS = 2_500_000L;
    public static final long MIN_BUDGET_NANOS = 500_000L;
    public static final long MAX_BUDGET_NANOS = 8_000_000L;

    private LightPollBudget() {}

    public static boolean isEnabled() {
        return !"false".equalsIgnoreCase(System.getProperty(ENABLED_PROP));
    }

    public static long budgetNanos() {
        String raw = System.getProperty(BUDGET_MS_PROP);
        if (raw == null || raw.isBlank()) return DEFAULT_BUDGET_NANOS;
        try {
            double ms = Double.parseDouble(raw.trim());
            if (!Double.isFinite(ms)) return DEFAULT_BUDGET_NANOS;
            long nanos = Math.round(ms * 1_000_000.0);
            if (nanos < MIN_BUDGET_NANOS) return MIN_BUDGET_NANOS;
            if (nanos > MAX_BUDGET_NANOS) return MAX_BUDGET_NANOS;
            return nanos;
        } catch (NumberFormatException ignored) {
            return DEFAULT_BUDGET_NANOS;
        }
    }

    /**
     * Drains queued light updates using the live {@link System#nanoTime()} clock.
     *
     * @return number of runnables executed
     */
    public static int drain(Deque<Runnable> queue) {
        return drain(queue, budgetNanos(), System::nanoTime);
    }

    /**
     * Drains queued light updates with an injectable monotonic clock for deterministic unit tests.
     *
     * @return number of runnables executed
     */
    public static int drain(Deque<Runnable> queue, long budgetNanos, LongSupplier nanoClock) {
        if (queue == null) return 0;
        int size = queue.size();
        if (size <= 0) return 0;

        if (size >= VANILLA_FLUSH_THRESHOLD) {
            int ran = 0;
            for (int i = 0; i < size; i++) {
                Runnable task = queue.poll();
                if (task == null) break;
                task.run();
                ran++;
            }
            return ran;
        }

        int minFloor = Math.min(size, Math.max(MIN_UPDATES_PER_POLL, size / 10));
        long deadline = nanoClock.getAsLong() + Math.max(0L, budgetNanos);
        int ran = 0;
        while (ran < size) {
            if (ran >= minFloor && (ran & 3) == 0 && nanoClock.getAsLong() >= deadline) {
                break;
            }
            Runnable task = queue.poll();
            if (task == null) break;
            task.run();
            ran++;
        }
        return ran;
    }
}
