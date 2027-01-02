package com.thelads.core.perf.speed.chunks;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Random;
import org.junit.jupiter.api.Test;

class WrapFactorTest {
    private static void same(int x, int d, long factor) {
        assertEquals(Math.floorMod(x, d), WrapFactor.floorMod(x, d, factor), () -> x + " mod " + d);
    }

    private static void edges(int d) {
        long factor = WrapFactor.of(d);
        for (int i = 0; i < 4; i++) {
            same(Integer.MIN_VALUE + i, d, factor);
            same(Integer.MAX_VALUE - i, d, factor);
        }
        int top = Integer.MAX_VALUE / d * d;
        for (int i = -2; i <= 0; i++) {
            same(top + i, d, factor);
            same(-top - i, d, factor);
        }
    }

    @Test
    void chunkGridWidths() {
        Random random = new Random(11);
        for (int d = 2; d <= 600; d++) {
            long factor = WrapFactor.of(d);
            edges(d);
            for (int x = -3 * d - 1; x <= 3 * d + 1; x++) same(x, d, factor);
            for (int i = 0; i < 500; i++) same(random.nextInt(), d, factor);
        }
    }

    @Test
    void largeDivisors() {
        for (int d : new int[] {65535, 65536, 65537, 1 << 30, (1 << 30) + 1, Integer.MAX_VALUE - 1, Integer.MAX_VALUE}) edges(d);
    }

    @Test
    void noFactorBelowTwo() {
        assertEquals(0L, WrapFactor.of(1));
        assertEquals(0L, WrapFactor.of(0));
        assertEquals(0L, WrapFactor.of(-5));
    }
}
