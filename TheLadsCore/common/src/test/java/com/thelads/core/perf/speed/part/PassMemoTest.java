package com.thelads.core.perf.speed.part;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

class PassMemoTest {
    @Test
    void answersLikeAMapInEveryPass() {
        PassMemo memo = new PassMemo();
        Random random = new Random(7);
        for (int pass = 0; pass < 20; pass++) {
            memo.begin();
            Map<Long, Integer> map = new HashMap<>();
            for (int i = 0; i < 5000; i++) {
                long key = (long) random.nextInt(60) - 30 << 38 | (long) random.nextInt(60) << 12 | random.nextInt(8);
                Integer known = map.get(key);
                assertEquals(known != null, memo.find(key));
                if (known != null) {
                    assertEquals(known, memo.value());
                } else {
                    int value = random.nextInt();
                    map.put(key, value);
                    memo.put(key, value);
                }
            }
            assertEquals(map.size(), memo.size());
        }
    }

    @Test
    void zeroIsAKeyLikeAnyOther() {
        PassMemo memo = new PassMemo();
        memo.begin();
        assertFalse(memo.find(0L));
        memo.put(0L, 5);
        assertTrue(memo.find(0L));
        assertEquals(5, memo.value());
        memo.put(0L, 6);
        assertTrue(memo.find(0L));
        assertEquals(6, memo.value());
        assertEquals(1, memo.size());
    }

    @Test
    void forgetsWhenThePassNumberGoesRound() {
        PassMemo memo = new PassMemo();
        memo.begin();
        memo.put(1L, 1); // written in pass 2
        memo.passNumber(-1);
        memo.begin();
        assertFalse(memo.find(1L));
        memo.begin();
        assertFalse(memo.find(1L));
    }
}
