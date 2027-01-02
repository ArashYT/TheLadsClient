package com.thelads.core.perf.speed.wgb;

/** How many new chunks may be worked on at once: more on a PC with many cores, the game's own number while ticks run late. */
public final class ChunkPace {
    public static final int MOST = 16;
    private static final long LATE_NANOS = 40_000_000L, FINE_NANOS = 25_000_000L;

    private volatile boolean late;

    /** Once per server tick, with the average tick time. Late above 40 ms, fine again only below 25 ms. */
    public void tick(long averageNanos) {
        if (averageNanos > LATE_NANOS) late = true;
        else if (averageNanos < FINE_NANOS) late = false;
    }

    /** Never below {@code vanilla}. */
    public int limit(int vanilla, int cores) {
        if (late) return vanilla;
        return Math.max(vanilla, Math.min(cores * 3 / 2, MOST));
    }
}
