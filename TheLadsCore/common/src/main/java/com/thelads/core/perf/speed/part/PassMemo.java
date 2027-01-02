package com.thelads.core.perf.speed.part;

import java.util.Arrays;

/** Remembers one int per long for the length of one pass. Starting the next pass forgets everything without clearing. */
public final class PassMemo {
    private long[] keys = new long[256];
    private int[] values = new int[256], passes = new int[256];
    private int pass = 1, size, found;

    public void begin() {
        size = 0;
        if (++pass == 0) { // went round: old marks would look new again
            Arrays.fill(passes, 0);
            pass = 1;
        }
    }

    /** @return whether the key is known; {@link #value()} then has its number */
    public boolean find(long key) {
        found = slot(key);
        return passes[found] == pass;
    }

    /** The number of the last {@link #find} that said yes. */
    public int value() { return values[found]; }

    public void put(long key, int value) {
        int at = slot(key);
        if (passes[at] != pass) {
            if (size * 2 >= keys.length) {
                grow();
                at = slot(key);
            }
            size++;
            keys[at] = key;
            passes[at] = pass;
        }
        values[at] = value;
    }

    int size() { return size; }

    /** Tests only. */
    void passNumber(int number) { pass = number; }

    /** Where the key is, or the free place it would go to. At most half of the places are taken, so there is one. */
    private int slot(long key) {
        long mixed = key * 0x9E3779B97F4A7C15L;
        int mask = keys.length - 1, at = (int) (mixed >>> 32) & mask;
        while (passes[at] == pass && keys[at] != key) at = at + 1 & mask;
        return at;
    }

    private void grow() {
        long[] oldKeys = keys;
        int[] oldValues = values, oldPasses = passes;
        keys = new long[oldKeys.length * 2];
        values = new int[keys.length];
        passes = new int[keys.length];
        for (int i = 0; i < oldKeys.length; i++) {
            if (oldPasses[i] != pass) continue;
            int at = slot(oldKeys[i]);
            keys[at] = oldKeys[i];
            values[at] = oldValues[i];
            passes[at] = pass;
        }
    }
}
