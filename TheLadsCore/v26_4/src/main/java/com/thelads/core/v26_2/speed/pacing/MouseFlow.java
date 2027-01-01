package com.thelads.core.v26_2.speed.pacing;

/**
 * Makes an even flow out of single mouse reports. A mouse that reports less often than frames are drawn, or not in step with them,
 * turns the camera by uneven amounts although the hand moves evenly. So each report is given out evenly over the time
 * until the next one is due, and a frame takes the share up to its moment. Nothing is added or lost: in the end exactly
 * what the mouse reported has been given out. The price is half a report interval of delay, so it is done only where that is
 * under a millisecond or where a frame gets fewer than four reports. Times in nanoseconds.
 */
final class MouseFlow {
    private static final int ROOM = 512, RATE_WINDOW = 32, RATE_MIN = 8;
    private static final long PAUSE = 50_000_000;
    private static final double LONGEST_SPREAD = 20e6, CHEAP_INTERVAL = 2e6;

    private static final class Report {
        long at;
        double x, y, spread, given;

        double dueBy(long t) {
            if (t < at) return 0;
            return spread <= 0 ? 1 : Math.min(1, (t - at) / spread);
        }
    }

    private final Report[] reports = new Report[ROOM];
    private int first, count;
    private double overflowX, overflowY;
    private long taken = Long.MIN_VALUE;

    private final long[] seen = new long[RATE_WINDOW];
    private int seenCount, seenNext;
    private long lastSeen, lastPlaced;
    private double interval;

    double takenX, takenY;

    MouseFlow() {
        for (int i = 0; i < ROOM; i++) reports[i] = new Report();
    }

    /** One report of the mouse, made at {@code t}; {@code frame} is how far frames are apart. */
    void add(long t, double x, double y, double frame) {
        boolean moving = seenCount > 0 && t - lastSeen < PAUSE;
        measure(t, moving);
        // Stamps are late by up to a frame if the system only looks that often: put them back on the mouse's own rhythm.
        long at = t;
        if (moving && interval > 0) at = Math.max(t - (long) Math.max(0, frame), Math.min(t, lastPlaced + (long) interval));
        lastSeen = t;
        lastPlaced = at;

        if (count == ROOM) {
            Report oldest = reports[first];
            overflowX += oldest.x * (1 - oldest.given);
            overflowY += oldest.y * (1 - oldest.given);
            first = (first + 1) % ROOM;
            count--;
        }
        Report r = reports[(first + count++) % ROOM];
        r.at = at;
        r.x = x;
        r.y = y;
        r.given = 0;
        r.spread = spreads(frame) ? Math.min(interval, LONGEST_SPREAD) : 0;
    }

    private boolean spreads(double frame) {
        return interval > 0 && (interval <= CHEAP_INTERVAL || frame < 4 * interval);
    }

    private void measure(long t, boolean moving) {
        if (!moving) seenCount = 0;
        seen[seenNext] = t;
        seenNext = (seenNext + 1) % RATE_WINDOW;
        if (seenCount < RATE_WINDOW) seenCount++;
        if (seenCount < RATE_MIN) return;
        long oldest = seen[(seenNext + RATE_WINDOW - seenCount) % RATE_WINDOW];
        double mean = (double) (t - oldest) / (seenCount - 1);
        interval = interval <= 0 ? mean : interval + 0.2 * (mean - interval);
    }

    /** Puts everything due up to {@code t} and not given out yet into {@link #takenX} and {@link #takenY}. */
    void take(long t) {
        taken = t = Math.max(t, taken);
        double x = overflowX, y = overflowY;
        overflowX = overflowY = 0;
        boolean done = true;
        for (int n = count, i = first; n > 0; n--, i = (i + 1) % ROOM) {
            Report r = reports[i];
            double due = r.dueBy(t);
            if (due > r.given) {
                x += r.x * (due - r.given);
                y += r.y * (due - r.given);
                r.given = due;
            }
            done &= due >= 1;
            if (done) {
                first = (first + 1) % ROOM;
                count--;
            }
        }
        takenX = x;
        takenY = y;
    }

    void clear() {
        count = 0;
        overflowX = overflowY = 0;
        taken = Long.MIN_VALUE;
    }

    boolean pending() {
        return count > 0;
    }

    double interval() {
        return interval;
    }
}
