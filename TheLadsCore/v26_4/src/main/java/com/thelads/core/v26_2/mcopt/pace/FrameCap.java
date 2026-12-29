package com.thelads.core.v26_2.mcopt.pace;

import com.thelads.core.perf.PreciseWait;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;

/**
 * The one owner of the frame cap: every FramerateLimiter.limitDisplayFPS call ends here instead of in vanilla's or the framepacer
 * mod's wait, and a frame that slept here gets no GPU wait from InputLatency26. The wait still sits between the present and the next
 * input poll. Deadlines are absolute (previous deadline + period), so a frame that comes late is made up for and the average meets the
 * cap. Render thread only. -Dlads.onePacer=false = the old waits; -Dlads.pacerSpinUs=n fixes the spin at the end of a wait.
 *
 * <p>A driver-side sleeper (Reflex) that takes the cap itself would make {@link #limit} return at once.
 */
public final class FrameCap {
    public static final boolean ON = Boolean.parseBoolean(System.getProperty("lads.onePacer", "true"));
    private static final long MIN_SPIN = 50_000L, MAX_SPIN = 250_000L;
    /** Shorter sleeps overshoot by more than they last, so they are spun. */
    private static final long MIN_SLEEP = 50_000L;
    /** How often a wait with a stop condition looks at it while asleep. */
    private static final long STOP_STEP = 1_000_000L;
    /** Sleeping while waiting for a GPU fence wakes up to a timer tick (0.5 ms) late: measured slower at 400+ fps, so opt-in. */
    private static final boolean FENCE_SLEEP = Boolean.getBoolean("lads.pacerFenceSleep");
    private static final long FIXED_SPIN = Long.getLong("lads.pacerSpinUs", -1L) * 1_000L;
    /** Recent average of how late sleeps wake up. */
    private static long overshoot = MAX_SPIN / 2;
    private static long deadline = System.nanoTime();
    private static boolean slept;

    private FrameCap() {}

    /** Waits until this frame's slot under the cap is over. */
    public static void limit(int framerateLimit) {
        long period = 1_000_000_000L / framerateLimit, next = deadline + period, late = System.nanoTime() - next;
        deadline = late > period ? next + late : next;
        slept = late < 0;
        if (slept) sleepUntil(next, null);
    }

    /** Whether the cap slept since the last call. */
    public static boolean takeSlept() {
        boolean was = slept;
        slept = false;
        return was;
    }

    /** FramePacer's waiter: returns the time once the deadline passed or stop answered true. */
    public static long until(long deadline, BooleanSupplier stop) {
        // parks without the timer can wake a millisecond or more late, too late for a GPU about to run dry
        return FENCE_SLEEP && HighResTimer.available() ? sleepUntil(deadline, stop) : PreciseWait.until(deadline, stop);
    }

    private static long sleepUntil(long deadline, BooleanSupplier stop) {
        long now;
        while ((now = System.nanoTime()) - deadline < 0 && (stop == null || !stop.getAsBoolean())) {
            long ask = deadline - now - spin();
            if (ask < MIN_SLEEP) {
                Thread.onSpinWait();
                continue;
            }
            if (stop != null) ask = Math.min(ask, STOP_STEP);
            long before = System.nanoTime();
            if (!HighResTimer.sleep(ask) && !Thread.interrupted()) LockSupport.parkNanos(ask); // interrupted: as vanilla's limiter
            long over = System.nanoTime() - before - ask;
            if (over >= 0) overshoot += (Math.min(over, 2_000_000L) - overshoot) / 8; // negative: woken early by a queued task's unpark
        }
        return now;
    }

    private static long spin() {
        return FIXED_SPIN >= 0 ? FIXED_SPIN : Math.max(MIN_SPIN, Math.min(MAX_SPIN, overshoot * 2));
    }
}
