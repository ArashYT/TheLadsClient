package com.thelads.core.perf.speed.gpub;

/** How many pictures to ask the screen for without VSync. */
public final class SpareImages {
    private static final int SPARE = 2;

    private SpareImages() {
    }

    /** The game's own number plus two, within the driver's limit ({@code 0} means it has none), never less than the game asks for. */
    public static int count(int vanilla, int limit) {
        int wanted = vanilla + SPARE;
        return limit == 0 ? wanted : Math.max(vanilla, Math.min(wanted, limit));
    }
}
