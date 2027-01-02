package com.thelads.core.v26_2.speed.join;

import it.unimi.dsi.fastutil.ints.IntArrays;
import it.unimi.dsi.fastutil.ints.IntComparator;
import java.util.Arrays;

/**
 * Method by vancevoj (Antimatter), rebuilt for Lads: plans the game's climate search tree on plain numbers. The game sorts
 * all nodes once per axis and works out both middles at every comparison, then makes tree objects for every axis it tries.
 * Here the middles are worked out once and only the chosen axis leaves anything behind.
 *
 * <p>A box has {@link #AXES} spans; box {@code i} lies at {@code i * AXES} in the arrays. Two boxes with the same middle on
 * every axis keep the order they came in, as in the game's stable sorts; the position as last key says the same.
 */
final class BoxTree {
    static final int AXES = 7, FANOUT = 19;

    /** Numbers of the boxes below this part in the order found, and its own box. No parts: small enough for the game itself. */
    record Part(int[] members, long[] lo, long[] hi, Part[] parts) {}

    private BoxTree() {}

    static Part plan(long[] lo, long[] hi, int count) {
        int[] all = new int[count];
        for (int i = 0; i < count; i++) all[i] = i;
        long[] boxLo = new long[AXES], boxHi = new long[AXES];
        surround(all, 0, count, lo, hi, boxLo, boxHi);
        return part(all, boxLo, boxHi, lo, hi);
    }

    private static Part part(int[] members, long[] boxLo, long[] boxHi, long[] lo, long[] hi) {
        int n = members.length;
        return new Part(members, boxLo, boxHi, n <= FANOUT ? null : split(members, lo, hi));
    }

    private static Part[] split(int[] members, long[] lo, long[] hi) {
        int n = members.length;
        long[] middles = new long[n * AXES];
        for (int i = 0; i < n; i++) {
            for (int axis = 0, from = members[i] * AXES; axis < AXES; axis++) middles[i * AXES + axis] = (lo[from + axis] + hi[from + axis]) / 2L;
        }
        int size = (int) Math.pow(FANOUT, Math.floor(Math.log(n - 0.01) / Math.log(FANOUT))); // the game's expression, rounding included

        int[] order = new int[n], sorted = new int[n], chosen = null;
        for (int i = 0; i < n; i++) order[i] = i;
        long[] boxLo = new long[AXES], boxHi = new long[AXES];
        long least = Long.MAX_VALUE;
        int chosenAxis = -1;
        for (int axis = 0; axis < AXES; axis++) {
            IntArrays.mergeSort(order, byMiddle(middles, axis));
            for (int i = 0; i < n; i++) sorted[i] = members[order[i]];
            long width = 0;
            for (int from = 0; from < n; from += size) {
                surround(sorted, from, Math.min(n, from + size), lo, hi, boxLo, boxHi);
                for (int a = 0; a < AXES; a++) width += Math.abs(boxHi[a] - boxLo[a]);
            }
            if (width < least) {
                least = width;
                chosenAxis = axis;
                chosen = sorted.clone();
            }
        }
        if (chosen == null) throw new IllegalStateException("no axis"); // the game fails here as well

        int groups = (n + size - 1) / size;
        long[][] groupLo = new long[groups][AXES], groupHi = new long[groups][AXES];
        long[] distances = new long[groups * AXES];
        int[] groupOrder = new int[groups];
        for (int g = 0; g < groups; g++) {
            groupOrder[g] = g;
            surround(chosen, g * size, Math.min(n, (g + 1) * size), lo, hi, groupLo[g], groupHi[g]);
            for (int a = 0; a < AXES; a++) distances[g * AXES + a] = Math.abs((groupLo[g][a] + groupHi[g][a]) / 2L);
        }
        IntArrays.mergeSort(groupOrder, byMiddle(distances, chosenAxis));
        Part[] parts = new Part[groups];
        for (int i = 0; i < groups; i++) {
            int g = groupOrder[i];
            parts[i] = part(Arrays.copyOfRange(chosen, g * size, Math.min(n, (g + 1) * size)), groupLo[g], groupHi[g], lo, hi);
        }
        return parts;
    }

    /** By the key of {@code first}, then of the axes after it, around the corner; last by position. */
    private static IntComparator byMiddle(long[] keys, int first) {
        return (a, b) -> {
            for (int i = 0, axis = first; i < AXES; i++, axis = axis + 1 == AXES ? 0 : axis + 1) {
                int c = Long.compare(keys[a * AXES + axis], keys[b * AXES + axis]);
                if (c != 0) return c;
            }
            return Integer.compare(a, b);
        };
    }

    private static void surround(int[] members, int from, int to, long[] lo, long[] hi, long[] boxLo, long[] boxHi) {
        Arrays.fill(boxLo, Long.MAX_VALUE);
        Arrays.fill(boxHi, Long.MIN_VALUE);
        for (int i = from; i < to; i++) {
            for (int axis = 0, at = members[i] * AXES; axis < AXES; axis++, at++) {
                if (lo[at] < boxLo[axis]) boxLo[axis] = lo[at];
                if (hi[at] > boxHi[axis]) boxHi[axis] = hi[at];
            }
        }
    }
}
