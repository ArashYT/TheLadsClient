package com.thelads.core.perf.speed.frame;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class GridLinesTest {
    @Test
    void everySectionOfTheWindowHasItsOwnLine() {
        for (int size : new int[] {1, 5, 33}) for (int lowest = -70; lowest <= 70; lowest++) {
            Set<Integer> seen = new HashSet<>();
            for (int line = 0; line < size; line++) {
                int section = GridLines.section(line, lowest, size);
                assertTrue(section >= lowest && section < lowest + size);
                assertEquals(line, Math.floorMod(section, size));
                seen.add(section);
            }
            assertEquals(size, seen.size());
        }
    }

    /** What the shortcut relies on: a line whose section stays needs no work, and one step changes exactly one line. */
    @Test
    void oneStepChangesOneLine() {
        int size = 25;
        for (int lowest = -60; lowest <= 60; lowest++) {
            int changed = 0;
            for (int line = 0; line < size; line++) {
                if (GridLines.section(line, lowest, size) != GridLines.section(line, lowest + 1, size)) changed++;
            }
            assertEquals(1, changed);
        }
    }
}
