package com.thelads.core.v26_2.speed.sima;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class PoiColumnsTest {
    private final PoiColumns<Object> columns = new PoiColumns<>();
    private final AtomicInteger reads = new AtomicInteger();

    private Object[] get(Object... stored) {
        return columns.get(5L, chunk -> {
            reads.incrementAndGet();
            return stored;
        });
    }

    @Test
    void readOnceUntilChanged() {
        Object[] first = get("a");
        assertSame(first, get("a"));
        assertEquals(1, reads.get());
        columns.changed(6L);
        get("a");
        assertEquals(1, reads.get());
        columns.changed(5L);
        assertEquals(2, get("a", "b").length);
        assertEquals(2, reads.get());
    }

    @Test
    void aChangeFromAnotherThreadForgetsEverything() throws InterruptedException {
        get("a");
        Thread other = new Thread(() -> columns.changed(5L));
        other.start();
        other.join();
        assertTrue(columns.usable());
        assertEquals(2, get("a", "b").length);
    }

    @Test
    void anUnreportedChangeIsFound() {
        get("a");
        assertThrows(IllegalStateException.class, () -> {
            for (int i = 0; i < 2000; i++) {
                get("a", "b");
            }
        });
        assertFalse(columns.usable());
    }
}
