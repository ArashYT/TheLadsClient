package com.thelads.core.v26_2.speed.mema;

import java.util.concurrent.ConcurrentHashMap;

/** Hands out the first of several equal values. Only open tables share; closing one frees the table, not the shared values. */
public final class InternTable<K, V> {
    private final int limit;
    private volatile ConcurrentHashMap<K, V> known = new ConcurrentHashMap<>();

    public InternTable(int limit) {
        this.limit = limit;
    }

    public boolean isOpen() {
        return known != null;
    }

    /** The value shared under {@code key}, or null. */
    public V find(K key) {
        ConcurrentHashMap<K, V> table = known;
        return table == null ? null : table.get(key);
    }

    /** The value to use for {@code key}: the one stored first, otherwise {@code value}. */
    public V share(K key, V value) {
        ConcurrentHashMap<K, V> table = known;
        if (table == null) return value;
        V first = table.get(key);
        if (first != null) return first;
        if (table.mappingCount() >= limit) return value;
        first = table.putIfAbsent(key, value);
        return first != null ? first : value;
    }

    void open() {
        if (known == null) known = new ConcurrentHashMap<>();
    }

    void close() {
        known = null;
    }
}
