package com.thelads.core.perf.speed.wga;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import org.junit.jupiter.api.Test;

class NearestCentresTest {
    /** The plain way: insert each centre in loop order, a later one going before an equal one. */
    private static int[][] plain(int[][] centres, int x, int y, int z) {
        int[] dist = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
        int[] slot = new int[4];
        for (int n = 0; n < centres.length; n++) {
            int dx = centres[n][0] - x, dy = centres[n][1] - y, dz = centres[n][2] - z;
            int d = dx * dx + dy * dy + dz * dz;
            for (int at = 0; at < 4; at++) {
                if (dist[at] < d) continue;
                for (int k = 3; k > at; k--) {
                    dist[k] = dist[k - 1];
                    slot[k] = slot[k - 1];
                }
                dist[at] = d;
                slot[at] = 100 + n;
                break;
            }
        }
        return new int[][] {dist, slot};
    }

    @Test
    void sameFourInTheSameOrder() {
        Random random = new Random(7);
        NearestCentres nearest = new NearestCentres();
        for (int round = 0; round < 3000; round++) {
            int x = random.nextInt(4000) - 2000, z = random.nextInt(4000) - 2000, row = random.nextInt(30) - 8;
            // a narrow spread makes many ties
            int spread = round % 3 == 0 ? 2 : 10;
            int[][] centres = new int[NearestCentres.CENTRES][];
            nearest.start(x, z, row * 12);
            int n = 0;
            for (int gx = 0; gx <= 1; gx++) {
                for (int gy = -1; gy <= 1; gy++) {
                    for (int gz = 0; gz <= 1; gz++) {
                        int[] c = {
                            ((x - 5 >> 4) + gx << 4) + random.nextInt(spread),
                            (row + gy) * 12 + random.nextInt(Math.min(9, spread)),
                            ((z - 5 >> 4) + gz << 4) + random.nextInt(spread)
                        };
                        assertFalse(nearest.holds(x, row * 12, z));
                        centres[n] = c;
                        nearest.add(100 + n++, c[0], c[1], c[2]);
                    }
                }
            }
            for (int y = row * 12 - 1; y < row * 12 + 11; y++) {
                assertTrue(nearest.holds(x, y, z));
                int[][] want = plain(centres, x, y, z);
                nearest.findTwo(y);
                nearest.findRest();
                assertEquals(want[0][0], nearest.distance1());
                assertEquals(want[0][1], nearest.distance2());
                assertEquals(want[0][2], nearest.distance3());
                assertEquals(want[0][3], nearest.distance4());
                assertEquals(want[1][0], nearest.slot1());
                assertEquals(want[1][1], nearest.slot2());
                assertEquals(want[1][2], nearest.slot3());
                assertEquals(want[1][3], nearest.slot4());
            }
            assertFalse(nearest.holds(x, row * 12 + 11, z));
            assertFalse(nearest.holds(x, row * 12 - 2, z));
            assertFalse(nearest.holds(x + 1, row * 12, z));
        }
    }
}
