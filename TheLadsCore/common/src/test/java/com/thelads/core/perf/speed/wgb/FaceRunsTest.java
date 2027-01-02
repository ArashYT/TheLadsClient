package com.thelads.core.perf.speed.wgb;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class FaceRunsTest {
    /** The game's own loop, written out for one of its three turns: a, b, c are the axes walked, outermost first. */
    private static void slow(BitSet cells, int[] size, int a, int b, int c, List<String> out) {
        int[] at = new int[3];
        for (at[a] = 0; at[a] < size[a]; at[a]++) {
            for (at[b] = 0; at[b] < size[b]; at[b]++) {
                boolean last = false;
                for (int i = 0; i <= size[c]; i++) {
                    at[c] = i;
                    boolean full = i != size[c] && cells.get((at[0] * size[1] + at[1]) * size[2] + at[2]);
                    if (!last && full) out.add(c * 2 + ":" + at[0] + "," + at[1] + "," + at[2]);
                    if (last && !full) {
                        at[c] = i - 1;
                        out.add(c * 2 + 1 + ":" + at[0] + "," + at[1] + "," + at[2]);
                    }
                    last = full;
                }
            }
        }
    }

    @Test
    void sameFacesInTheSameOrder() {
        Random random = new Random(3);
        for (int round = 0; round < 400; round++) {
            int[] size = {random.nextInt(7), random.nextInt(7), random.nextInt(7)};
            BitSet cells = new BitSet();
            double filled = random.nextDouble() * 1.2;
            for (int i = 0; i < size[0] * size[1] * size[2]; i++) if (random.nextDouble() < filled) cells.set(i);
            List<String> expected = new ArrayList<>(), actual = new ArrayList<>();
            slow(cells, size, 0, 1, 2, expected);
            slow(cells, size, 2, 0, 1, expected);
            slow(cells, size, 1, 2, 0, expected);
            FaceRuns.walk(cells, size[0], size[1], size[2], (d, x, y, z) -> actual.add(d + ":" + x + "," + y + "," + z));
            assertEquals(expected, actual);
        }
    }
}
