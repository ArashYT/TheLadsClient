package com.thelads.core.perf.speed.wga;

/**
 * How far down an answer given at one height stays the same while the column goes on downwards through solid blocks: each
 * method returns the lowest height that still gets the answer of height {@code y}.
 */
public final class Reach {
    /** The same all the way down. */
    public static final int ALL = Integer.MIN_VALUE;

    private Reach() {}

    private static int clamp(long y) {
        return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, y));
    }

    /** For {@code value <= limit} where the value grows by one per block downwards (blocks above). */
    public static int growing(int y, int value, int limit) {
        return value <= limit ? clamp((long) y - limit + value) : ALL;
    }

    /** For {@code value <= limit} where the value shrinks by one per block downwards (blocks below). */
    public static int shrinking(int y, int value, int limit) {
        return value <= limit ? ALL : clamp((long) y - value + limit + 1);
    }

    /** For {@code y >= limit}. */
    public static int atLeast(int y, int limit) {
        return y >= limit ? limit : ALL;
    }

    /** For a gradient: true up to {@code yes}, else false from {@code no} on, and a roll per block in between. */
    public static int gradient(int y, int yes, int no) {
        if (y <= yes) return ALL;
        return y >= no ? Math.max(no, yes + 1) : y;
    }
}
