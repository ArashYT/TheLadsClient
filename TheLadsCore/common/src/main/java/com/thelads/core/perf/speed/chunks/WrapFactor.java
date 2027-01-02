package com.thelads.core.perf.speed.chunks;

/**
 * {@link Math#floorMod(int, int)} for a divisor that stays the same, by multiplying with its reciprocal.
 *
 * <p>With f = floor(2^63 / d), the high half of (2x + 1) * f is floor((x + 0.5) / d - e) with |e| below 2^-32. x + 0.5 is at
 * least 0.5 away from every multiple of d, so for any int d of 2 or more e never moves it across one: the quotient is
 * exactly floor(x / d) for every int x.
 */
public final class WrapFactor {
    private WrapFactor() {}

    /** The factor of {@code divisor}, or 0 when there is none (below 2). */
    public static long of(int divisor) {
        return divisor < 2 ? 0L : Long.divideUnsigned(Long.MIN_VALUE, divisor);
    }

    public static int floorMod(int x, int divisor, long factor) {
        return x - (int) Math.multiplyHigh(2L * x + 1L, factor) * divisor;
    }
}
