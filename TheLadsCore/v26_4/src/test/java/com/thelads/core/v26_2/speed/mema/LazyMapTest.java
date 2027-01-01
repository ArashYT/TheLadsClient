package com.thelads.core.v26_2.speed.mema;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LazyMapTest {
    private final List<String> asked = new ArrayList<>();
    private final LazyMap<String, Integer, String> map = new LazyMap<>(Map.of("a", 1, "b", 2, "bad", 0), (key, source) -> {
        asked.add(key);
        return source == 0 ? null : key + source;
    });

    @Test
    void makesEachValueOnceAndOnlyWhenAsked() {
        assertEquals("a1", map.get("a"));
        assertEquals("a1", map.getOrDefault("a", "none"));
        assertEquals("none", map.getOrDefault("bad", "none"));
        assertEquals("none", map.getOrDefault("bad", "none"));
        assertEquals("none", map.getOrDefault("unknown", "none"));
        assertEquals(List.of("a", "bad"), asked);
    }

    @Test
    void fillingGapsMakesNothing() {
        assertEquals("x", map.putIfAbsent("a", "x"));
        assertNull(map.putIfAbsent("new", "x"));
        assertEquals(List.of(), asked);
        assertEquals("a1", map.get("a"));
        assertEquals("x", map.get("new"));
    }

    @Test
    void whatCannotBeMadeBecomesTheFilledGap() {
        map.putIfAbsent("bad", "missing");
        assertEquals("missing", map.get("bad"));
        assertEquals("missing", map.getOrDefault("bad", "none"));
        assertNull(map.get("unknown"));
        assertEquals("missing", Map.copyOf(map).get("bad"));
    }

    @Test
    void aGapFoundBeforeItIsFilledIsFilledToo() {
        assertNull(map.get("bad"));
        assertNull(map.putIfAbsent("bad", "missing"));
        assertEquals("missing", map.get("bad"));
    }

    @Test
    void readingItAllMakesItAll() {
        map.put("b", "own");
        assertEquals(Map.of("a", "a1", "b", "own"), Map.copyOf(map));
        assertFalse(asked.contains("b"));
    }

    @Test
    void closedMakesNothingMore() {
        map.get("a");
        map.close();
        assertEquals("a1", map.get("a"));
        assertNull(map.get("b"));
        assertEquals(1, map.size());
    }

    @Test
    void theIdentityMapIsTheSameMap() {
        IdentityHashMap<String, String> view = map.asIdentityMap();
        assertEquals("a1", view.get("a"));
        assertEquals(List.of("a"), asked);
        view.putAll(Map.of("b", "own"));
        assertEquals("own", map.get("b"));
        assertEquals(2, view.size());
        assertEquals("a1", view.remove("a"));
        assertNull(map.get("a"));
    }
}
