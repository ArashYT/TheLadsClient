package com.thelads.core.v26_2.speed.sima;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.function.LongFunction;

/**
 * For each chunk the point of interest sections that exist, bottom to top. Most chunks have none, and the game asks
 * every one of the 24 or more sections of each chunk each time. One thread only, the one that made it.
 */
public final class PoiColumns<S> {
    private static final int MOST = 4096;
    private static final int CHECK_EVERY = 1024;

    private final Long2ObjectOpenHashMap<S[]> columns = new Long2ObjectOpenHashMap<>();
    private final Thread owner = Thread.currentThread();
    private volatile boolean off;
    /** Set by other threads that put a section: the owner then forgets everything it knows. */
    private volatile boolean stale;
    private int untilCheck = CHECK_EVERY;

    public boolean usable() {
        return !off && Thread.currentThread() == owner;
    }

    /** A section of this chunk was put into the storage. */
    public void changed(long chunk) {
        if (Thread.currentThread() == owner) {
            columns.remove(chunk);
        } else {
            stale = true;
        }
    }

    /**
     * The sections of this chunk, read with the given function when they are not known yet. Now and then a known column
     * is read again; a difference throws, and turns this off for good.
     */
    public S[] get(long chunk, LongFunction<S[]> read) {
        if (stale) {
            stale = false;
            columns.clear();
        }
        S[] known = columns.get(chunk);
        if (known == null) {
            // Reading may load the chunk, which reports changes, so store afterwards.
            S[] fresh = read.apply(chunk);
            if (columns.size() >= MOST) {
                columns.clear();
            }
            columns.put(chunk, fresh);
            return fresh;
        }
        if (--untilCheck <= 0) {
            untilCheck = CHECK_EVERY;
            S[] fresh = read.apply(chunk);
            if (!same(known, fresh)) {
                off = true;
                throw new IllegalStateException("known point of interest sections differ from the stored ones");
            }
        }
        return known;
    }

    private static boolean same(Object[] a, Object[] b) {
        if (a.length != b.length) {
            return false;
        }
        for (int i = 0; i < a.length; i++) {
            if (a[i] != b[i]) {
                return false;
            }
        }
        return true;
    }
}
