package com.thelads.core.perf.speed.wgb;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class BeardSumTest {
    private record Part(int kind, int x0, int y0, int z0, int x1, int y1, int z1, int ground) {}

    /** Shaped like the game's: 0 from a distance of 6 on. */
    private static float bury(float dx, float dy, float dz) {
        float d = dx * dx + dy * dy + dz * dz;
        return d >= 36.0F ? 0.0F : 1.0F - (float) Math.sqrt(d) / 6.0F;
    }

    /** Shaped like the game's: 0 outside -12 to 11, and never 0 inside. */
    private static float beard(int dx, int dy, int dz, int toGround) {
        if (dx < -12 || dx > 11 || dy < -12 || dy > 11 || dz < -12 || dz > 11) return 0.0F;
        return -(toGround + 0.5F) / (1.0F + dx * dx + dy * dy + dz * dz);
    }

    private static int outside(int at, int low, int high) {
        return Math.max(0, Math.max(low - at, at - high));
    }

    /** Every part at one block, as the game does it. */
    private static float slow(List<Part> parts, int x, int y, int z) {
        float sum = 0.0F;
        for (Part p : parts) {
            int dx = outside(x, p.x0, p.x1), dz = outside(z, p.z0, p.z1), up = y - p.ground;
            sum += switch (p.kind) {
                case 0 -> bury(dx, up / 2.0F, dz);
                case 1 -> beard(dx, up, dz, up) * 0.8F;
                case 2 -> beard(dx, outside(y, p.ground, p.y1), dz, up) * 0.8F;
                case 3 -> bury(dx / 2.0F, outside(y, p.y0, p.y1) / 2.0F, dz / 2.0F) * 0.8F;
                default -> beard(x - p.x0, y - p.y0, z - p.z0, y - p.y0) * 0.4F;
            };
        }
        return sum;
    }

    @Test
    void sameNumbersAsAskingEveryPartAtEveryCell() {
        Random random = new Random(11);
        for (int round = 0; round < 150; round++) {
            int[] size = {1 + random.nextInt(17), 1 + random.nextInt(40), 1 + random.nextInt(17)};
            int[] step = {1 << random.nextInt(3), 1 << random.nextInt(4), 1 << random.nextInt(3)};
            int[] min = {random.nextInt(64) - 32, random.nextInt(64) - 64, random.nextInt(64) - 32};
            int[] stride = {size[1] * size[2], 1, size[1]};
            int[] from = new int[3], to = new int[3];
            for (int a = 0; a < 3; a++) {
                from[a] = random.nextInt(Math.min(3, size[a]));
                to[a] = size[a] - 1 - random.nextInt(2);
            }
            List<Part> parts = new ArrayList<>();
            for (int n = random.nextInt(8); n > 0; n--) {
                int x = random.nextInt(90) - 45, y = random.nextInt(120) - 70, z = random.nextInt(90) - 45;
                parts.add(new Part(random.nextInt(5), x, y, z, x + random.nextInt(20), y + random.nextInt(20), z + random.nextInt(20),
                        y + random.nextInt(30) - 5));
            }
            float[] expected = new float[size[0] * size[1] * size[2]], actual = new float[expected.length];
            for (int x = from[0]; x <= to[0]; x++) {
                for (int z = from[2]; z <= to[2]; z++) {
                    for (int y = from[1]; y <= to[1]; y++) {
                        expected[x * stride[0] + y + z * stride[2]] =
                                slow(parts, min[0] + x * step[0], min[1] + y * step[1], min[2] + z * step[2]);
                    }
                }
            }
            BeardSum sum = new BeardSum(actual, min, step, stride, from, to, BeardSumTest::bury, BeardSumTest::beard);
            for (Part p : parts) {
                switch (p.kind) {
                    case 0 -> sum.bury(p.x0, p.z0, p.x1, p.z1, p.ground);
                    case 1 -> sum.beardThin(p.x0, p.z0, p.x1, p.z1, p.ground);
                    case 2 -> sum.beardBox(p.x0, p.z0, p.x1, p.y1, p.z1, p.ground);
                    case 3 -> sum.encapsulate(p.x0, p.y0, p.z0, p.x1, p.y1, p.z1);
                    default -> sum.junction(p.x0, p.y0, p.z0);
                }
            }
            assertArrayEquals(expected, actual);
        }
    }
}
