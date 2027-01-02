package com.thelads.core.v26_2.speed.sima;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unimi.dsi.fastutil.longs.LongAVLTreeSet;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongSortedSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.LongPredicate;
import org.junit.jupiter.api.Test;

class SectionColumnsTest {
    /** The game's walk: every key of the row, sorted out afterwards. */
    private static boolean plainWalk(LongSortedSet ids, int x, int yMin, int yMax, int zMin, int zMax, LongPredicate stop) {
        LongIterator it = ids.subSet(SectionColumns.key(x, 0, 0), SectionColumns.key(x, -1, -1) + 1L).iterator();
        while (it.hasNext()) {
            long key = it.nextLong();
            int y = SectionColumns.y(key);
            int z = SectionColumns.z(key);
            if (y >= yMin && y <= yMax && z >= zMin && z <= zMax && stop.test(key)) {
                return true;
            }
        }
        return false;
    }

    private static LongAVLTreeSet randomSet(Random random) {
        LongAVLTreeSet set = new LongAVLTreeSet();
        for (int i = 0; i < 400; i++) {
            set.add(randomKey(random));
        }
        return set;
    }

    private static long randomKey(Random random) {
        return SectionColumns.key(random.nextInt(5) - 2, random.nextInt(8) - 4, random.nextInt(13) - 6);
    }

    @Test
    void keyPartsComeBack() {
        for (int v : new int[] {0, 1, -1, 77, -77, 500_000, -500_000}) {
            assertEquals(v, SectionColumns.z(SectionColumns.key(3, 5, v)));
            assertEquals(v, SectionColumns.y(SectionColumns.key(-3, v, 9)));
        }
    }

    @Test
    void sameKeysInTheSameOrder() {
        Random random = new Random(1);
        for (int round = 0; round < 200; round++) {
            LongAVLTreeSet set = randomSet(random);
            SectionColumns columns = new SectionColumns(() -> {
                throw new AssertionError("copy differs");
            });
            for (int i = 0; i < 60; i++) {
                int x = random.nextInt(5) - 2;
                int zMin = random.nextInt(14) - 7;
                int zMax = zMin + random.nextInt(6) - 1;
                int yMin = random.nextInt(9) - 5;
                int yMax = yMin + random.nextInt(5) - 1;
                int most = random.nextInt(30) + 1;
                List<Long> want = new ArrayList<>();
                List<Long> set1 = new ArrayList<>();
                List<Long> copy = new ArrayList<>();
                boolean stopped = plainWalk(set, x, yMin, yMax, zMin, zMax, k -> want.add(k) && want.size() == most);
                assertEquals(stopped, SectionColumns.walkSet(set, x, yMin, yMax, zMin, zMax,
                        k -> set1.add(k) && set1.size() == most));
                assertEquals(stopped, columns.walk(set, x, yMin, yMax, zMin, zMax,
                        k -> copy.add(k) && copy.size() == most));
                assertEquals(want, set1);
                assertEquals(want, copy);
                long changed = randomKey(random);
                if (random.nextInt(4) == 0 && (random.nextBoolean() ? set.add(changed) : set.remove(changed))) {
                    columns.changed(changed);
                }
            }
        }
    }

    @Test
    void sameKeysWhenOneIsAddedDuringTheWalk() {
        Random random = new Random(2);
        for (int round = 0; round < 3000; round++) {
            LongAVLTreeSet a = randomSet(random);
            LongAVLTreeSet b = new LongAVLTreeSet(a);
            SectionColumns columns = new SectionColumns(() -> { });
            int x = random.nextInt(5) - 2;
            int zMin = random.nextInt(10) - 6;
            int zMax = zMin + random.nextInt(5);
            // Read twice, so the third walk uses a copy.
            columns.walk(b, x, -4, 4, zMin, zMax, k -> false);
            columns.walk(b, x, -4, 4, zMin, zMax, k -> false);
            int when = random.nextInt(6) + 1;
            long added = SectionColumns.key(x, random.nextInt(8) - 4, random.nextInt(13) - 6);
            List<Long> want = new ArrayList<>();
            List<Long> got = new ArrayList<>();
            plainWalk(a, x, -4, 4, zMin, zMax, k -> {
                want.add(k);
                if (want.size() == when) {
                    a.add(added);
                }
                return false;
            });
            columns.walk(b, x, -4, 4, zMin, zMax, k -> {
                got.add(k);
                if (got.size() == when && b.add(added)) {
                    columns.changed(added);
                }
                return false;
            });
            assertEquals(want, got);
        }
    }

    @Test
    void boundsTheGameHasToDoItself() {
        assertTrue(SectionColumns.fits(-1_875_000, 1_875_000, -1_875_000, 1_875_000));
        assertFalse(SectionColumns.fits(0, 1 << 21, 0, 0));
        assertFalse(SectionColumns.fits(0, 0, -(1 << 21) - 1, 0));
    }

    @Test
    void anUnreportedChangeTurnsTheCopiesOff() {
        LongAVLTreeSet set = new LongAVLTreeSet();
        set.add(SectionColumns.key(1, 0, 1));
        AtomicInteger told = new AtomicInteger();
        SectionColumns columns = new SectionColumns(told::incrementAndGet);
        columns.walk(set, 1, 0, 0, 0, 9, k -> false);
        columns.walk(set, 1, 0, 0, 0, 9, k -> false);
        set.add(SectionColumns.key(1, 0, 2));
        for (int i = 0; i < 2000 && columns.usable(); i++) {
            columns.walk(set, 1, 0, 0, 0, 9, k -> false);
        }
        assertEquals(1, told.get());
        assertFalse(columns.usable());
    }

    @Test
    void onlyTheOwnerUsesTheCopies() throws InterruptedException {
        SectionColumns columns = new SectionColumns(() -> { });
        boolean[] usable = {true};
        Thread other = new Thread(() -> {
            usable[0] = columns.usable();
            columns.changed(SectionColumns.key(1, 1, 1));
        });
        assertTrue(columns.usable());
        other.start();
        other.join();
        assertFalse(usable[0]);
        assertFalse(columns.usable());
    }
}
