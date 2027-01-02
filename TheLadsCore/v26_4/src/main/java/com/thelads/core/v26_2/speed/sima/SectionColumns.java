package com.thelads.core.v26_2.speed.sima;

import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongSortedSet;
import java.util.Arrays;
import java.util.function.LongPredicate;

/**
 * Walks the entity sections of one chunk column row (all sections with the same x) without stepping over the ones
 * outside the wanted z range. A section key is x (22 bits), z (22 bits), y (20 bits), and the game keeps the keys sorted,
 * so for one x the order is z 0, 1, 2 ... and then the negative z, each with all its y together.
 *
 * <p>The static walks read the game's own sorted set. An instance additionally keeps sorted copies of rows that are
 * read again and again. Copies belong to one thread, the one that made the instance; every other thread reads the set.
 */
public final class SectionColumns {
    private static final int SLOTS = 256;
    private static final int CHECK_EVERY = 1024;
    private static final int LIMIT = 1 << 21;
    private static final long FIELD = 0x3FFFFFL;
    private static final long Y_FIELD = 0xFFFFFL;

    /** Told once when a copy turns out to differ from the set; the copies are then off for good. */
    private final Runnable onMismatch;
    private final Thread owner = Thread.currentThread();
    private final int[] rowX = new int[SLOTS];
    private final int[] rowReads = new int[SLOTS];
    private final long[][] rows = new long[SLOTS][];
    private volatile boolean off;
    private int changes;
    private int untilCheck = CHECK_EVERY;

    public SectionColumns(Runnable onMismatch) {
        this.onMismatch = onMismatch;
    }

    /** Whether the walks below give the game's own result for these bounds. Otherwise the game has to do it itself. */
    public static boolean fits(int xMin, int xMax, int zMin, int zMax) {
        return xMin >= -LIMIT && xMax < LIMIT - 1 && zMin >= -LIMIT && zMax < LIMIT;
    }

    static long key(int x, int y, int z) {
        return (x & FIELD) << 42 | (z & FIELD) << 20 | y & Y_FIELD;
    }

    static int z(long key) {
        return (int) (key << 22 >> 42);
    }

    static int y(long key) {
        return (int) (key << 44 >> 44);
    }

    /** True if this thread may use the copies now. */
    public boolean usable() {
        return !off && Thread.currentThread() == owner;
    }

    /** The set got or lost this key. */
    public void changed(long key) {
        if (Thread.currentThread() != owner) {
            off = true;
            return;
        }
        changes++;
        int x = (int) (key >> 42);
        int slot = x & SLOTS - 1;
        if (rowX[slot] == x) {
            rows[slot] = null;
            rowReads[slot] = 0;
        }
    }

    /**
     * Calls stop for every key of row x inside the bounds, in the order of the set, until it says true. Returns whether
     * it did. Keys added or removed by the callback show up (or not) exactly as they do for an iterator of the set.
     */
    public static boolean walkSet(LongSortedSet ids, int x, int yMin, int yMax, int zMin, int zMax, LongPredicate stop) {
        if (yMin > yMax || zMin > zMax) {
            return false;
        }
        boolean twoRuns = zMin < 0 && zMax >= 0;
        long from = twoRuns ? key(x, 0, 0) : key(x, 0, zMin);
        long to = (twoRuns ? key(x, -1, -1) : key(x, -1, zMax)) + 1L;
        return walkRest(ids.subSet(from, to).iterator(), yMin, yMax, zMin, zMax, stop);
    }

    private static boolean walkRest(LongIterator it, int yMin, int yMax, int zMin, int zMax, LongPredicate stop) {
        while (it.hasNext()) {
            long key = it.nextLong();
            if (inside(key, yMin, yMax, zMin, zMax) && stop.test(key)) {
                return true;
            }
        }
        return false;
    }

    private static boolean inside(long key, int yMin, int yMax, int zMin, int zMax) {
        int y = y(key);
        int z = z(key);
        return y >= yMin && y <= yMax && z >= zMin && z <= zMax;
    }

    /** Like {@link #walkSet}, from the copy of the row if there is one. Only when {@link #usable()}. */
    public boolean walk(LongSortedSet ids, int x, int yMin, int yMax, int zMin, int zMax, LongPredicate stop) {
        if (yMin > yMax || zMin > zMax) {
            return false;
        }
        long[] keys = row(ids, x);
        if (keys == null) {
            return walkSet(ids, x, yMin, yMax, zMin, zMax, stop);
        }
        boolean twoRuns = zMin < 0 && zMax >= 0;
        int i = twoRuns ? 0 : firstAtLeast(keys, 0, key(x, 0, zMin));
        int seen = changes;
        while (i < keys.length) {
            long key = keys[i];
            int z = z(key);
            if (z < zMin || z > zMax) {
                if (!twoRuns) {
                    return false;
                }
                i = firstAtLeast(keys, i, key(x, 0, zMin));
                continue;
            }
            int y = y(key);
            if (y >= yMin && y <= yMax) {
                if (stop.test(key)) {
                    return true;
                }
                if (seen != changes) {
                    return i + 1 < keys.length && walkChanged(ids, x, keys[i + 1], yMin, yMax, zMin, zMax, stop);
                }
            }
            i++;
        }
        return false;
    }

    /**
     * The set changed under the walk. An iterator of the set has picked its next key already and finds the one after it
     * when it hands that next key out, so do the same.
     */
    private static boolean walkChanged(LongSortedSet ids, int x, long next, int yMin, int yMax, int zMin, int zMax,
            LongPredicate stop) {
        long end = key(x, -1, -1) + 1L;
        LongIterator rest = ids.subSet(next + 1L, end).iterator();
        if (inside(next, yMin, yMax, zMin, zMax) && stop.test(next)) {
            return true;
        }
        return walkRest(rest, yMin, yMax, zMin, zMax, stop);
    }

    /** The copy of row x, made when it is read the second time since it last changed; null before that. */
    private long[] row(LongSortedSet ids, int x) {
        int slot = x & SLOTS - 1;
        if (rowX[slot] != x) {
            rowX[slot] = x;
            rowReads[slot] = 0;
            rows[slot] = null;
        }
        long[] keys = rows[slot];
        if (keys == null) {
            if (rowReads[slot]++ == 0) {
                return null;
            }
            keys = copy(ids, x);
            rows[slot] = keys;
        } else if (--untilCheck <= 0) {
            untilCheck = CHECK_EVERY;
            if (!Arrays.equals(keys, copy(ids, x))) {
                off = true;
                onMismatch.run();
                return null;
            }
        }
        return keys;
    }

    private static long[] copy(LongSortedSet ids, int x) {
        return ids.subSet(key(x, 0, 0), key(x, -1, -1) + 1L).toLongArray();
    }

    private static int firstAtLeast(long[] keys, int from, long wanted) {
        int low = from;
        int high = keys.length;
        while (low < high) {
            int middle = low + high >>> 1;
            if (keys[middle] < wanted) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        return low;
    }
}
