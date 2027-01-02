package com.thelads.core.perf.speed.tick;

/**
 * The game's random numbers, one step at a time on a plain number: the 48-bit generator java.util.Random and Minecraft share.
 * Lets a place be drawn first and the generator itself be moved only when the game has to do that place.
 */
public final class PlaceDraws {
    private static final long MASK = (1L << 48) - 1;

    private PlaceDraws() {}

    /** The state after one more draw. */
    public static long next(long state) {
        return state * 0x5DEECE66DL + 0xBL & MASK;
    }

    /** What nextInt(2^bits) returns when the generator has just arrived at {@code state}. */
    public static int below(long state, int bits) {
        return (int) (state >>> 48 - bits);
    }

    /** What nextFloat() returns in Minecraft's generators when they have just arrived at {@code state}. */
    public static float fraction(long state) {
        return (int) (state >>> 24) * 5.9604645E-8F;
    }
}
