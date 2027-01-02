package com.thelads.core.perf.speed.gpua;

/** Orders floats in linear time, with the result of a stable merge sort under {@link Float#compare}, largest first. */
public final class RadixOrder {
    private static final int BITS = 11, BUCKETS = 1 << BITS, MASK = BUCKETS - 1, PASSES = 3;

    private RadixOrder() {}

    /** The positions in {@code keys} from the largest key to the smallest; equal keys stay in index order. */
    public static int[] descending(float[] keys) {
        int n = keys.length;
        long[] from = new long[n], to = new long[n];
        int[] counts = new int[BUCKETS * PASSES];
        for (int i = 0; i < n; i++) {
            int key = rank(keys[i]);
            from[i] = (long) key << 32 | i;
            for (int pass = 0; pass < PASSES; pass++) counts[pass * BUCKETS + (key >>> pass * BITS & MASK)]++;
        }
        for (int pass = 0; pass < PASSES; pass++) {
            int base = pass * BUCKETS, shift = 32 + pass * BITS;
            // all in one bucket: this digit changes nothing
            if (n == 0 || counts[base + ((int) (from[0] >>> shift) & MASK)] == n) continue;
            int start = 0;
            for (int b = base; b < base + BUCKETS; b++) {
                int count = counts[b];
                counts[b] = start;
                start += count;
            }
            for (long entry : from) to[counts[base + ((int) (entry >>> shift) & MASK)]++] = entry;
            long[] swap = from;
            from = to;
            to = swap;
        }
        int[] order = new int[n];
        for (int i = 0; i < n; i++) order[i] = (int) from[i];
        return order;
    }

    /** Unsigned rank, smaller for a larger float: NaN, infinity, ..., 0.0, -0.0, ..., -infinity. */
    private static int rank(float key) {
        int bits = Float.floatToIntBits(key); // one NaN only, as Float.compare sees it
        return bits >= 0 ? bits ^ 0x7FFFFFFF : bits;
    }
}
