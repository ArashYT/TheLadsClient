package com.thelads.core.perf.speed.text;

import java.util.HashMap;
import java.util.Map;

/**
 * A bounded map in two generations: when the young one is full it becomes the old one and the previous old one is dropped,
 * unless an entry was used in between. Holds at most twice the limit plus one entry. Not thread-safe.
 */
public final class TextMemory<V> {
    private record Kept<V>(ContentKey key, V value, int weight) {}

    private static final int SEEN_BITS = 12;

    private final int maxWeight;
    private final int[] seen = new int[1 << SEEN_BITS];
    private Map<ContentKey, Kept<V>> young = new HashMap<>(), old = new HashMap<>();
    private int youngWeight;

    /** @param maxWeight of one generation */
    public TextMemory(int maxWeight) {
        this.maxWeight = maxWeight;
    }

    /** @return the kept value, or null */
    public V get(ContentKey probe) {
        Kept<V> kept = young.get(probe);
        if (kept != null) return kept.value;
        kept = old.remove(probe);
        if (kept == null) return null;
        add(kept);
        return kept.value;
    }

    /** True from the second call for the same content on, so text that changes all the time is never stored. */
    public boolean seenBefore(ContentKey probe) {
        int hash = probe.hashCode();
        int slot = hash * 0x9E3779B9 >>> 32 - SEEN_BITS;
        if (seen[slot] == hash) return true;
        seen[slot] = hash;
        return false;
    }

    /** @param key a {@link ContentKey#copy()} */
    public void put(ContentKey key, V value, int weight) {
        old.remove(key);
        add(new Kept<>(key, value, weight));
    }

    public void clear() {
        young = new HashMap<>();
        old = new HashMap<>();
        youngWeight = 0;
    }

    public int size() { return young.size() + old.size(); }

    private void add(Kept<V> kept) {
        if (youngWeight >= maxWeight) {
            old = young;
            young = new HashMap<>();
            youngWeight = 0;
        }
        Kept<V> replaced = young.put(kept.key, kept);
        youngWeight += kept.weight - (replaced == null ? 0 : replaced.weight);
    }
}
