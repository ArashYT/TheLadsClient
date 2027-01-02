package com.thelads.core.perf.speed.tick;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Random;
import org.junit.jupiter.api.Test;

class PlaceDrawsTest {
    private static final long SCRAMBLE = 0x5DEECE66DL, MASK = (1L << 48) - 1;

    @Test
    void sameNumbersAsTheGenerator() {
        for (long seed : new long[] {0, 1, -1, 42, Long.MIN_VALUE, 987654321987654321L}) {
            Random random = new Random(seed);
            long state = (seed ^ SCRAMBLE) & MASK;
            for (int i = 0; i < 5000; i++) {
                state = PlaceDraws.next(state);
                assertEquals(random.nextInt(16), PlaceDraws.below(state, 4));
                state = PlaceDraws.next(state);
                assertEquals(random.nextInt(32), PlaceDraws.below(state, 5));
                state = PlaceDraws.next(state);
                assertEquals(random.nextInt(1 << 24) * 5.9604645E-8F, PlaceDraws.fraction(state));
            }
        }
    }
}
