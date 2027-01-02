package com.thelads.core.perf.speed.simb;

import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * For each key the entries that need it, plus the entries that must always be looked at. Entries are numbers in list
 * order; the answer comes back in that order, so the first match stays the first match. Fixed once built.
 */
public final class Shortlist<K> {
    private final Map<K, int[]> byKey;
    private final int[] always;

    private Shortlist(Map<K, int[]> byKey, int[] always) {
        this.byKey = byKey;
        this.always = always;
    }

    /** Entry numbers for any of the keys, sorted, each once. */
    public int[] candidates(K[] keys, int count) {
        int total = always.length;
        for (int i = 0; i < count; i++) {
            int[] list = byKey.get(keys[i]);
            if (list != null) total += list.length;
        }
        int[] all = Arrays.copyOf(always, total);
        int at = always.length;
        for (int i = 0; i < count; i++) {
            int[] list = byKey.get(keys[i]);
            if (list == null) continue;
            System.arraycopy(list, 0, all, at, list.length);
            at += list.length;
        }
        Arrays.sort(all);
        int kept = 0;
        for (int i = 0; i < total; i++) {
            if (kept == 0 || all[kept - 1] != all[i]) all[kept++] = all[i];
        }
        return kept == total ? all : Arrays.copyOf(all, kept);
    }

    public static final class Builder<K> {
        private final Map<K, Ints> byKey = new IdentityHashMap<>();
        private final Ints always = new Ints();

        public void always(int entry) { always.add(entry); }

        public void under(K key, int entry) { byKey.computeIfAbsent(key, k -> new Ints()).add(entry); }

        public Shortlist<K> build() {
            Map<K, int[]> fixed = new IdentityHashMap<>(byKey.size());
            byKey.forEach((key, list) -> fixed.put(key, list.cut()));
            return new Shortlist<>(fixed, always.cut());
        }
    }

    private static final class Ints {
        private int[] values = new int[4];
        private int size;

        void add(int value) {
            if (size == values.length) values = Arrays.copyOf(values, size * 2);
            values[size++] = value;
        }

        int[] cut() { return Arrays.copyOf(values, size); }
    }
}
