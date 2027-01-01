package com.thelads.core.v26_2.speed.quit;

/**
 * How long a closing game has had nothing left to save. Every look that still sees a save starts the count again, so the
 * limit is never spent on saving.
 */
final class QuitClock {
    private final long limitNanos;
    private long idleSince;

    QuitClock(long limitNanos, long now) {
        this.limitNanos = limitNanos;
        idleSince = now;
    }

    /** True once the whole limit has passed since the last look that saw a save (or since the start). */
    boolean due(boolean saving, long now) {
        if (saving) idleSince = now;
        return !saving && now - idleSince >= limitNanos;
    }
}
