package com.thelads.core.v26_2.speed.boot;

import java.util.concurrent.atomic.AtomicReferenceArray;

/**
 * Yes/no answers to questions about three objects, told apart by identity. A fixed number of places: a newer answer takes
 * the place of an older one, so it never grows. Safe from several threads, because an entry never changes.
 */
public final class IdentityAnswers {
    private record Entry(Object a, Object b, Object c, boolean answer) {}

    private final AtomicReferenceArray<Entry> places;
    private final int mask;

    /** @param bits the table has 2^bits places */
    public IdentityAnswers(int bits) {
        places = new AtomicReferenceArray<>(1 << bits);
        mask = (1 << bits) - 1;
    }

    private int place(Object a, Object b, Object c) {
        int h = (System.identityHashCode(a) * 31 + System.identityHashCode(b)) * 31 + System.identityHashCode(c);
        h *= 0x9E3779B9;
        return (h ^ h >>> 16) & mask;
    }

    /** The kept answer, or null. */
    public Boolean get(Object a, Object b, Object c) {
        Entry e = places.get(place(a, b, c));
        return e != null && e.a == a && e.b == b && e.c == c ? (Boolean) e.answer : null;
    }

    public void put(Object a, Object b, Object c, boolean answer) {
        places.set(place(a, b, c), new Entry(a, b, c, answer));
    }
}
