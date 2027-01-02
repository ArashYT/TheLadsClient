package com.thelads.core.perf.speed.frame;

/** Which section a line of the rotating section grid holds: every line keeps its sections until the window passes them. */
public final class GridLines {
    private GridLines() {}

    /** The section in {@code line} (0 to {@code size} - 1) of a window of {@code size} sections that starts at {@code lowest}. */
    public static int section(int line, int lowest, int size) {
        return lowest + Math.floorMod(line - lowest, size);
    }
}
