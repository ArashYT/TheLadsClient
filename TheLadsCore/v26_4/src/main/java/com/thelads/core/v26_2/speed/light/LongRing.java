package com.thelads.core.v26_2.speed.light;

import java.util.Arrays;

/** First in, first out; longs are always added and taken in pairs (block, entry). */
final class LongRing {
    private static final int KEEP = 1 << 15;
    private long[] data = new long[1024];
    private int head, tail; // run on without wrapping into the array; only their difference and low bits count

    boolean isEmpty() {
        return head == tail;
    }

    void add(long block, long entry) {
        if (tail - head == data.length) grow();
        int at = tail & data.length - 1;
        data[at] = block;
        data[at + 1] = entry;
        tail += 2;
    }

    long take() {
        return data[head++ & data.length - 1];
    }

    void clear() {
        head = tail = 0;
        if (data.length > KEEP) data = new long[1024];
    }

    private void grow() {
        int start = head & data.length - 1, size = data.length;
        long[] larger = Arrays.copyOfRange(data, start, start + size * 2);
        System.arraycopy(data, 0, larger, size - start, start);
        data = larger;
        head = 0;
        tail = size;
    }
}
