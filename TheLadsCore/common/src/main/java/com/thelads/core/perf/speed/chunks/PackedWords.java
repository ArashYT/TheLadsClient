package com.thelads.core.perf.speed.chunks;

/** Reads one value out of packed longs in which no value crosses from one long into the next. */
public final class PackedWords {
    public static final int MIN_BITS = 4, MAX_BITS = 8;

    private PackedWords() {}

    /**
     * The value at {@code index}, or -1 for a width this does not know. The caller has checked the index. Each width has
     * its own constant divisor, so the compiler needs no division.
     */
    public static int read(long[] words, int bits, int index) {
        switch (bits) {
            case 4: return (int) (words[index >>> 4] >>> ((index & 15) << 2)) & 15;
            case 5: {
                int word = index / 12;
                return (int) (words[word] >>> (index - word * 12) * 5) & 31;
            }
            case 6: {
                int word = index / 10;
                return (int) (words[word] >>> (index - word * 10) * 6) & 63;
            }
            case 7: {
                int word = index / 9;
                return (int) (words[word] >>> (index - word * 9) * 7) & 127;
            }
            case 8: return (int) (words[index >>> 3] >>> ((index & 7) << 3)) & 255;
            default: return -1;
        }
    }
}
