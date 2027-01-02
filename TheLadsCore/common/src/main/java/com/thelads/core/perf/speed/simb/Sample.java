package com.thelads.core.perf.speed.simb;

/**
 * Picks the calls whose answer is compared with the game's own: the first few, then one in a while.
 * The counter is racy on purpose; a lost count only moves the next check.
 */
public final class Sample {
    private final int first, mask;
    private int count;

    /** @param every a power of two */
    public Sample(int first, int every) {
        if (Integer.bitCount(every) != 1) throw new IllegalArgumentException("not a power of two: " + every);
        this.first = first;
        this.mask = every - 1;
    }

    public boolean next() {
        int n = count;
        count = n == Integer.MAX_VALUE ? first : n + 1;
        return n < first || (n & mask) == 0;
    }
}
