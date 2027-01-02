package com.thelads.core.perf.speed.simb;

/** The level's number row for random block spots, without an object per spot. */
public final class SpotDice {
    private SpotDice() {}

    public static int roll(int value) { return value * 3 + 1013904223; }

    public static int x(int value) { return value >> 2 & 15; }

    public static int y(int value) { return value >> 18 & 15; }

    public static int z(int value) { return value >> 10 & 15; }
}
