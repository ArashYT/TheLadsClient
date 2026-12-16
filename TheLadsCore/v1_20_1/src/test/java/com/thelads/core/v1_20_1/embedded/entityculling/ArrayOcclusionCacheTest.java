package com.thelads.core.v1_20_1.embedded.entityculling;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.thelads.core.v1_20_1.embedded.entityculling.occlusion.cache.ArrayOcclusionCache;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** resetCache zeroes only the entries written since the last reset; every read must match upstream's full zero fill. */
class ArrayOcclusionCacheTest {
    @Test
    void readsMatchAFullResetModel() {
        int reach = 8, size = reach * 2;
        ArrayOcclusionCache cache = new ArrayOcclusionCache(reach);
        int[] model = new int[size * size * size];
        Random random = new Random(42);
        for (int round = 0; round < 2000; round++) {
            if (random.nextInt(round < 1000 ? 8 : 300) == 0) { // the long runs write more entries than the list holds (64)
                cache.resetCache();
                java.util.Arrays.fill(model, 0);
            }
            int x = random.nextInt(size), y = random.nextInt(size), z = random.nextInt(size), key = x + y * size + z * size * size;
            switch (random.nextInt(4)) {
                case 0 -> { cache.setVisible(x, y, z); model[key] |= 1; }
                case 1 -> { cache.setHidden(x, y, z); model[key] |= 2; }
                case 2 -> { assertEquals(model[key], cache.getState(x, y, z)); cache.setLastVisible(); model[key] |= 1; }
                default -> { assertEquals(model[key], cache.getState(x, y, z)); cache.setLastHidden(); model[key] |= 2; }
            }
            for (int k = 0; k < model.length; k++) assertEquals(model[k], cache.getState(k % size, k / size % size, k / (size * size)), "key " + k + " round " + round);
        }
    }
}
