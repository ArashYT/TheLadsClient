package com.thelads.core.v26_2.speed.pacing;

import com.thelads.core.perf.speed.SpeedFeature;
import net.minecraft.util.Util;

/**
 * pacing.exactClock between {@link MotionClock} and the game. The game places everything by whole milliseconds; here each frame
 * gets its exact moment. Only what is drawn changes: when ticks run, and so when packets leave, stays the game's own count.
 * While Flashback records or replays, all of it is the game's own ({@link ReplayClock}). Render thread only.
 */
public final class ExactClock {
    private static final MotionClock CLOCK = new MotionClock();
    /** The moment of this frame on the game's clock; it counts from the tick sums until the picture took it. */
    private static double gameMs;
    private static boolean fresh;

    private ExactClock() {}

    private static boolean active() {
        return SpeedFeature.PACING_EXACT_CLOCK.on() && !ReplayClock.inUse();
    }

    public static void begin() {
        fresh = false;
        if (active()) CLOCK.begin(System.nanoTime());
    }

    public static void present() {
        if (active()) CLOCK.present(System.nanoTime());
    }

    /** The game has counted its ticks for this frame. */
    public static void ticksCounted(ExactTimer timer, int ticks, boolean vsync) {
        if (!active()) return;
        try {
            long now = System.nanoTime(), gameNow = Util.getNanos(); // two clocks, read together
            long moment = CLOCK.pick(now, vsync);
            if (ticks > 0) moment = CLOCK.pickForTick();
            gameMs = (gameNow + (moment - now)) / 1e6;
            timer.lads$speed$pacing$showGame(gameMs);
            fresh = true;
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.PACING_EXACT_CLOCK, t);
        }
    }

    public static void realTimeCounted(ExactTimer timer) {
        if (fresh && active()) timer.lads$speed$pacing$showReal(gameMs);
        fresh = false;
    }

    /** The moment this frame shows (System.nanoTime), or now while none is chosen. */
    static long momentOrNow() {
        return fresh && active() ? CLOCK.shown() : System.nanoTime();
    }
}
