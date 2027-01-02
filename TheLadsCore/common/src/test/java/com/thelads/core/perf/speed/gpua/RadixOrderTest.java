package com.thelads.core.perf.speed.gpua;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import java.util.Arrays;
import java.util.Comparator;
import java.util.Random;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class RadixOrderTest {
    /** Object sorts of the JDK are stable merge sorts. */
    private static void check(float[] keys) {
        Integer[] expected = IntStream.range(0, keys.length).boxed().toArray(Integer[]::new);
        Arrays.sort(expected, (Comparator<Integer>) (a, b) -> Float.compare(keys[b], keys[a]));
        assertArrayEquals(Arrays.stream(expected).mapToInt(Integer::intValue).toArray(), RadixOrder.descending(keys));
    }

    @Test
    void randomDistances() {
        Random random = new Random(1);
        for (int n : new int[] {0, 1, 2, 3, 1023, 1024, 5000, 40000}) {
            float[] keys = new float[n];
            for (int i = 0; i < n; i++) keys[i] = random.nextFloat() * 65536;
            check(keys);
        }
    }

    @Test
    void manyTies() {
        Random random = new Random(2);
        for (int kinds : new int[] {1, 2, 7, 100}) {
            float[] keys = new float[4096];
            for (int i = 0; i < keys.length; i++) keys[i] = (random.nextInt(kinds) - kinds / 2) * 0.25F;
            check(keys);
        }
    }

    @Test
    void anyBits() {
        Random random = new Random(3);
        float[] keys = new float[20000];
        for (int i = 0; i < keys.length; i++) keys[i] = Float.intBitsToFloat(random.nextInt());
        check(keys);
    }

    @Test
    void specialValues() {
        float[] special = {
            0.0F, -0.0F, Float.NaN, Float.intBitsToFloat(0xFFC00001), Float.intBitsToFloat(0x7F800001), Float.POSITIVE_INFINITY,
            Float.NEGATIVE_INFINITY, Float.MIN_VALUE, -Float.MIN_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, 1, -1
        };
        Random random = new Random(4);
        float[] keys = new float[3000];
        for (int i = 0; i < keys.length; i++) keys[i] = special[random.nextInt(special.length)];
        check(keys);
    }

    @Test
    void alreadySorted() {
        float[] up = new float[2000], down = new float[2000];
        for (int i = 0; i < 2000; i++) {
            up[i] = i;
            down[i] = -i;
        }
        check(up);
        check(down);
    }
}
