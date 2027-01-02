package com.thelads.core.perf.speed.wga;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.function.IntPredicate;
import org.junit.jupiter.api.Test;

class ReachTest {
    private static final int FLOOR = -60;

    /** Walks down for real and compares where the answer first changes. */
    private static void same(int y, int reach, IntPredicate answer) {
        int low = y;
        while (low > FLOOR && answer.test(low - 1) == answer.test(y)) low--;
        assertEquals(low, Math.max(FLOOR, reach), () -> "from " + y);
    }

    @Test
    void everyKindReachesExactlyAsFarAsItsAnswer() {
        for (int y = -20; y <= 20; y++) {
            for (int limit = -12; limit <= 12; limit++) {
                int from = y;
                int most = limit;
                for (int value = -3; value <= 15; value++) {
                    int at = value;
                    same(y, Reach.growing(y, value, limit), h -> at + (from - h) <= most);
                    same(y, Reach.shrinking(y, value, limit), h -> at - (from - h) <= most);
                }
                same(y, Reach.atLeast(y, limit), h -> h >= most);
            }
        }
    }

    @Test
    void gradientOnlyStretchesOutsideItsRolls() {
        for (int yes = -6; yes <= 6; yes++) {
            for (int no = -6; no <= 6; no++) {
                for (int y = -20; y <= 20; y++) {
                    int reach = Reach.gradient(y, yes, no);
                    if (y > yes && y < no) {
                        assertEquals(y, reach);
                    } else {
                        int top = yes;
                        int bottom = no;
                        // 1 = true, 0 = false, others = rolled
                        for (int h = y; h >= Math.max(FLOOR, reach); h--) {
                            assertEquals(y <= top, h <= top);
                            assertEquals(y > top && y >= bottom, h > top && h >= bottom);
                        }
                    }
                }
            }
        }
    }

    @Test
    void hugeNumbersDoNotWrap() {
        assertEquals(Integer.MIN_VALUE, Reach.growing(-64, 1, Integer.MAX_VALUE));
        assertEquals(Reach.ALL, Reach.shrinking(0, 5, Integer.MAX_VALUE));
        assertEquals(Integer.MIN_VALUE, Reach.shrinking(-64, Integer.MAX_VALUE, -100));
    }
}
