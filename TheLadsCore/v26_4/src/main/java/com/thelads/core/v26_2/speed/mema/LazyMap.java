package com.thelads.core.v26_2.speed.mema;

import com.thelads.core.perf.speed.SpeedFeature;
import java.util.AbstractMap;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;

/**
 * A map whose values are made from {@code sources} when they are first asked for, on the thread that asks. Anything that needs
 * the whole map (its size, going through it, removing) makes the rest first, so readers of the whole map see what they expect.
 * A source that gives null or an error counts as absent, or as the value {@link #putIfAbsent} offered, and is not tried again.
 */
final class LazyMap<K, S, V> extends AbstractMap<K, V> {
    private final ConcurrentHashMap<K, V> made = new ConcurrentHashMap<>();
    private final Set<Object> failed = ConcurrentHashMap.newKeySet();
    /** Read: making a value. Write: ending that, so nothing is being made once {@link #close} returns. */
    private final ReentrantReadWriteLock gate = new ReentrantReadWriteLock();
    private volatile Map<K, S> sources; // null once closed
    private volatile BiFunction<K, S, V> maker;
    /** What {@link #putIfAbsent} offered for values still to be made: one for all, the game fills every gap with the same. */
    private volatile V fallback;

    LazyMap(Map<K, S> sources, BiFunction<K, S, V> maker) {
        this.sources = sources;
        this.maker = maker;
    }

    @Override
    public V get(Object key) {
        if (key == null) return null;
        V value = made.get(key);
        if (value != null) return value;
        // Asked again: it may have been made, and the sources dropped, since the line above.
        return sources == null || failed.contains(key) ? made.get(key) : make(key);
    }

    @SuppressWarnings("unchecked")
    private V make(Object key) {
        gate.readLock().lock();
        try {
            Map<K, S> from = sources;
            S source = from == null ? null : from.get(key);
            if (source == null) return made.get(key);
            V value = maker.apply((K) key, source);
            if (value == null) return failed((K) key);
            V first = made.putIfAbsent((K) key, value);
            return first != null ? first : value;
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.MEM_LAZY_MODELS, t);
            return failed((K) key);
        } finally {
            gate.readLock().unlock();
        }
    }

    private V failed(K key) {
        failed.add(key); // before reading the fallback: putIfAbsent sets that first and then looks here
        V offered = fallback;
        if (offered != null) made.putIfAbsent(key, offered);
        return made.get(key);
    }

    /** Makes everything that is still missing and lets go of the sources. */
    void complete() {
        Map<K, S> from = sources;
        if (from == null) return;
        for (K key : from.keySet()) get(key);
        close();
    }

    /** Makes nothing more: what was never asked for is absent from now on. */
    void close() {
        gate.writeLock().lock();
        try {
            sources = null;
            maker = null;
        } finally {
            gate.writeLock().unlock();
        }
    }

    @Override
    public V getOrDefault(Object key, V otherwise) {
        V value = get(key);
        return value != null ? value : otherwise;
    }

    @Override
    public boolean containsKey(Object key) {
        return get(key) != null;
    }

    /** Unlike other maps this does not make a value just to return it as the previous one. */
    @Override
    public V put(K key, V value) {
        return made.put(key, value);
    }

    /**
     * For a value that is still to be made this returns {@code value}: callers ask only whether there was one. Should making it
     * fail later, {@code value} takes its place.
     */
    @Override
    public V putIfAbsent(K key, V value) {
        Map<K, S> from = sources;
        if (from != null && !made.containsKey(key) && from.get(key) != null) {
            if (fallback == null) fallback = value;
            if (!failed.contains(key)) return value;
        }
        return made.putIfAbsent(key, value);
    }

    @Override
    public V remove(Object key) {
        complete();
        return made.remove(key);
    }

    @Override
    public Set<Map.Entry<K, V>> entrySet() {
        complete();
        return made.entrySet();
    }

    /** This map as the class vanilla's code asks for. Block states compare by identity, so both kinds find the same. */
    IdentityHashMap<K, V> asIdentityMap() {
        return new View<>(this);
    }

    private static final class View<K, V> extends IdentityHashMap<K, V> {
        private final transient LazyMap<K, ?, V> lazy;

        View(LazyMap<K, ?, V> lazy) {
            super(1);
            this.lazy = lazy;
        }

        @Override public V get(Object key) { return lazy.get(key); }
        @Override public V getOrDefault(Object key, V otherwise) { return lazy.getOrDefault(key, otherwise); }
        @Override public boolean containsKey(Object key) { return lazy.containsKey(key); }
        @Override public boolean containsValue(Object value) { return lazy.containsValue(value); }
        @Override public V put(K key, V value) { return lazy.put(key, value); }
        @Override public V putIfAbsent(K key, V value) { return lazy.putIfAbsent(key, value); }
        @Override public void putAll(Map<? extends K, ? extends V> more) { lazy.putAll(more); }
        @Override public V remove(Object key) { return lazy.remove(key); }
        @Override public boolean remove(Object key, Object value) { return lazy.entrySet().remove(Map.entry(key, value)); }
        @Override public boolean replace(K key, V before, V after) {
            if (lazy.get(key) != before) return false;
            lazy.put(key, after);
            return true;
        }
        @Override public int size() { return lazy.size(); }
        @Override public boolean isEmpty() { return lazy.isEmpty(); }
        @Override public void clear() { lazy.clear(); }
        @Override public Set<K> keySet() { return lazy.keySet(); }
        @Override public Collection<V> values() { return lazy.values(); }
        @Override public Set<Map.Entry<K, V>> entrySet() { return lazy.entrySet(); }
        @Override public void forEach(BiConsumer<? super K, ? super V> action) { lazy.forEach(action); }
        @Override public void replaceAll(BiFunction<? super K, ? super V, ? extends V> change) { lazy.replaceAll(change); }
        @Override public boolean equals(Object other) { return other == this || lazy.equals(other); }
        @Override public int hashCode() { return lazy.hashCode(); }
        @Override public Object clone() { return new IdentityHashMap<>(lazy); }
    }
}
