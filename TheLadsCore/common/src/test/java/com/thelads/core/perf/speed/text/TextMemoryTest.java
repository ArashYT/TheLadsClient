package com.thelads.core.perf.speed.text;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TextMemoryTest {
    private static ContentKey key(int n) {
        ContentKey key = new ContentKey(1, 0);
        key.number(n);
        return key;
    }

    @Test
    void staysBounded() {
        TextMemory<Integer> memory = new TextMemory<>(10);
        for (int i = 0; i < 1000; i++) {
            memory.put(key(i), i, 1);
            assertTrue(memory.size() <= 20);
        }
        assertEquals(Integer.valueOf(999), memory.get(key(999)));
        assertNull(memory.get(key(0)));
    }

    @Test
    void heavyEntriesCountMore() {
        TextMemory<Integer> memory = new TextMemory<>(10);
        for (int i = 0; i < 100; i++) memory.put(key(i), i, 5);
        assertTrue(memory.size() <= 4);
    }

    @Test
    void usedEntriesSurvive() {
        TextMemory<Integer> memory = new TextMemory<>(10);
        memory.put(key(-1), -1, 1);
        for (int i = 0; i < 1000; i++) {
            memory.put(key(i), i, 1);
            assertEquals(Integer.valueOf(-1), memory.get(key(-1)));
        }
    }

    @Test
    void storedOnlyAfterTheSecondSight() {
        TextMemory<Integer> memory = new TextMemory<>(10);
        assertFalse(memory.seenBefore(key(5)));
        assertTrue(memory.seenBefore(key(5)));
        assertFalse(memory.seenBefore(key(6)));
    }

    @Test
    void clearForgetsValues() {
        TextMemory<Integer> memory = new TextMemory<>(2);
        for (int i = 0; i < 4; i++) memory.put(key(i), i, 1);
        memory.clear();
        assertEquals(0, memory.size());
        assertNull(memory.get(key(3)));
    }
}
