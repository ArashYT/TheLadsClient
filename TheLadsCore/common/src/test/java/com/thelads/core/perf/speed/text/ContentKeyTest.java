package com.thelads.core.perf.speed.text;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ContentKeyTest {
    private static ContentKey key(String item, int... numbers) {
        ContentKey key = new ContentKey(8, 2);
        key.item(item, 7);
        for (int n : numbers) key.number(n);
        return key;
    }

    @Test
    void equalContentIsEqualWhateverTheCapacity() {
        ContentKey probe = key(new String("red"), 1, 2, 3);
        ContentKey copy = key("red", 1, 2, 3).copy();
        assertEquals(copy, probe);
        assertEquals(probe, copy);
        assertEquals(copy.hashCode(), probe.hashCode());
    }

    @Test
    void differentContentDiffers() {
        assertNotEquals(key("red", 1, 2, 3), key("red", 1, 2));
        assertNotEquals(key("red", 1, 2, 3), key("red", 1, 2, 4));
        assertNotEquals(key("red", 1), key("blue", 1)); // same hash on purpose
    }

    @Test
    void copyDoesNotFollowTheProbe() {
        ContentKey probe = key("red", 1, 2);
        ContentKey copy = probe.copy();
        probe.clear();
        probe.number(9);
        assertEquals(key("red", 1, 2), copy);
        assertEquals(2, copy.numbers());
        assertEquals(2, copy.numberAt(1));
        assertEquals("red", copy.itemAt(0));
        assertEquals(1, probe.numbers());
        assertEquals(0, probe.items());
    }

    @Test
    void saysWhenFull() {
        ContentKey key = new ContentKey(1, 1);
        assertTrue(key.number(1));
        assertFalse(key.number(2));
        assertTrue(key.item("a", 0));
        assertFalse(key.item("b", 0));
    }
}
