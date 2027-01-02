package com.thelads.core.v26_2.speed.light;

import static org.junit.jupiter.api.Assertions.assertEquals;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayDeque;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import org.junit.jupiter.api.Test;

class LightMarksTest {
    @Test
    void marksTheSameSectionsAsTheGame() {
        for (int i = 0; i < 4096; i++) {
            long block = BlockPos.asLong(-32 + (i & 15), 48 + (i >> 8), 16 + (i >> 4 & 15));
            LongOpenHashSet game = new LongOpenHashSet(), ours = new LongOpenHashSet();
            SectionPos.aroundAndAtBlockPos(block, game::add);
            LightMarks.forEach(SectionPos.blockToSection(block), LightMarks.around(i), ours::add);
            assertEquals(game, ours);
        }
    }

    @Test
    void rowsFindEveryChangedBlock() {
        Random random = new Random(7);
        for (int round = 0; round < 3000; round++) {
            byte[] before = new byte[2048];
            random.nextBytes(before);
            byte[] after = before.clone();
            int expected = 0;
            for (int n = random.nextInt(4); n > 0; n--) {
                int index = random.nextInt(4096);
                after[index >> 1] ^= (byte) (1 + random.nextInt(15) << ((index & 1) << 2));
            }
            for (int i = 0; i < 4096; i++) {
                int shift = (i & 1) << 2;
                if ((before[i >> 1] >> shift & 15) != (after[i >> 1] >> shift & 15)) expected |= LightMarks.around(i);
            }
            assertEquals(expected, LightMarks.changed(before, after));
        }
    }

    @Test
    void ringKeepsTheOrderWhileGrowing() {
        Random random = new Random(3);
        LongRing ring = new LongRing();
        ArrayDeque<Long> plain = new ArrayDeque<>();
        for (int i = 0; i < 200_000; i++) {
            if (random.nextInt(100) < (i / 20_000 % 2 == 0 ? 65 : 40)) {
                long a = random.nextLong(), b = random.nextLong();
                ring.add(a, b);
                plain.add(a);
                plain.add(b);
            } else if (!plain.isEmpty()) {
                assertEquals(plain.poll(), ring.take());
                assertEquals(plain.poll(), ring.take());
            }
            assertEquals(plain.isEmpty(), ring.isEmpty());
        }
    }
}
