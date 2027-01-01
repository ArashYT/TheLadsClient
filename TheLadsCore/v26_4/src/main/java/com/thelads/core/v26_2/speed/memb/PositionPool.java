package com.thelads.core.v26_2.speed.memb;

import java.util.concurrent.atomic.AtomicReferenceArray;

/**
 * One object per position for positions from 0 to 63 on each axis, which is where structure templates live. The table
 * grows a 16x16x16 page at a time and is bounded by that box; anything outside it is handed back unchanged.
 */
public final class PositionPool<T> {
    private static final int SPAN = 64;
    private final AtomicReferenceArray<AtomicReferenceArray<T>> pages = new AtomicReferenceArray<>(4 * 4 * 4);

    /** The pooled object for this position; {@code fresh} (which must equal it) becomes it when there is none yet. */
    public T intern(int x, int y, int z, T fresh) {
        if (x < 0 || y < 0 || z < 0 || x >= SPAN || y >= SPAN || z >= SPAN) return fresh;
        int pageIndex = (x >> 4) << 4 | (y >> 4) << 2 | z >> 4;
        AtomicReferenceArray<T> page = pages.get(pageIndex);
        if (page == null) {
            pages.compareAndSet(pageIndex, null, new AtomicReferenceArray<>(4096));
            page = pages.get(pageIndex);
        }
        int slot = (x & 15) << 8 | (y & 15) << 4 | z & 15;
        T held = page.get(slot);
        if (held != null) return held;
        return page.compareAndSet(slot, null, fresh) ? fresh : page.get(slot);
    }
}
