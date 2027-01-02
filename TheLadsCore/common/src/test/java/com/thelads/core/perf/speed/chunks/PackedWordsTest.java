package com.thelads.core.perf.speed.chunks;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Random;
import org.junit.jupiter.api.Test;

class PackedWordsTest {
    @Test
    void readsWhatWasPacked() {
        Random random = new Random(7);
        for (int bits = PackedWords.MIN_BITS; bits <= PackedWords.MAX_BITS; bits++) {
            int perWord = 64 / bits;
            int[] values = new int[4096];
            long[] words = new long[(values.length + perWord - 1) / perWord];
            for (int i = 0; i < values.length; i++) {
                values[i] = random.nextInt(1 << bits);
                words[i / perWord] |= (long) values[i] << i % perWord * bits;
            }
            for (int i = 0; i < values.length; i++) assertEquals(values[i], PackedWords.read(words, bits, i), bits + " bits at " + i);
        }
    }

    @Test
    void otherWidthsAreRefused() {
        long[] words = {-1L};
        for (int bits : new int[] {0, 1, 2, 3, 9, 15, 32}) assertEquals(-1, PackedWords.read(words, bits, 0));
    }
}
