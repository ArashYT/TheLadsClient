package com.thelads.core.perf.speed.simb;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import org.junit.jupiter.api.Test;

class ShortlistTest {
    @Test
    void listOrderEachOnce() {
        Shortlist.Builder<Object> builder = new Shortlist.Builder<>();
        Object a = new Object(), b = new Object(), unknown = new Object();
        for (int i = 0; i < 20; i += 2) builder.under(a, i);
        builder.under(b, 3);
        builder.under(b, 4);
        builder.always(1);
        builder.always(30);
        Shortlist<Object> list = builder.build();
        assertArrayEquals(new int[] {1, 30}, list.candidates(new Object[] {unknown}, 1));
        assertArrayEquals(new int[] {1, 30}, list.candidates(new Object[] {a}, 0));
        assertArrayEquals(new int[] {1, 3, 4, 30}, list.candidates(new Object[] {b, b, unknown}, 3));
        assertArrayEquals(new int[] {0, 1, 2, 3, 4, 6, 8, 10, 12, 14, 16, 18, 30}, list.candidates(new Object[] {a, b}, 2));
    }

    @Test
    void emptyIsEmpty() {
        assertArrayEquals(new int[0], new Shortlist.Builder<Object>().build().candidates(new Object[] {"x"}, 1));
    }
}
