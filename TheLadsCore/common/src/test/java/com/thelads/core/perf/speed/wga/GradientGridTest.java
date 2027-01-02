package com.thelads.core.perf.speed.wga;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import java.util.Random;
import org.junit.jupiter.api.Test;

/** Against a point by point calculation that spells out the noise's definition. */
class GradientGridTest {
    private static final int[][] GRADIENTS = {
        {1, 1, 0}, {-1, 1, 0}, {1, -1, 0}, {-1, -1, 0}, {1, 0, 1}, {-1, 0, 1}, {1, 0, -1}, {-1, 0, -1},
        {0, 1, 1}, {0, -1, 1}, {0, 1, -1}, {0, -1, -1}, {1, 1, 0}, {0, -1, 1}, {-1, 1, 0}, {0, -1, -1}
    };

    private static int at(byte[] shuffle, int i) {
        return shuffle[i & 255] & 255;
    }

    private static double wrap(double v) {
        double half = Math.nextDown(1.6777216E7);
        return v >= -half && v < half ? v : v - Math.floor(v / 3.3554432E7 + 0.5) * 3.3554432E7;
    }

    private static float smooth(float v) {
        return v * v * v * (v * (v * 6.0F - 15.0F) + 10.0F);
    }

    private static float mix(float t, float a, float b) {
        return a + t * (b - a);
    }

    private static float point(byte[] shuffle, double[] offset, double askedX, double askedY, double askedZ, double smear) {
        double x = wrap(askedX) + offset[0], y = wrap(askedY) + offset[1], z = wrap(askedZ) + offset[2];
        int fx = (int) Math.floor(x), fy = (int) Math.floor(y), fz = (int) Math.floor(z);
        float rx = (float) (x - fx), rz = (float) (z - fz);
        double inside = y - fy;
        float ry = (float) inside;
        if (smear != 0) {
            double limit = askedY >= 0 && askedY < inside ? askedY : inside;
            ry = (float) (inside - (int) Math.floor(limit / smear + 1.0E-7F) * smear);
        }
        float[] d = new float[8];
        for (int corner = 0; corner < 8; corner++) {
            int cx = corner & 1, cy = corner >> 1 & 1, cz = corner >> 2;
            int[] g = GRADIENTS[at(shuffle, at(shuffle, at(shuffle, fx + cx) + fy + cy) + fz + cz) & 15];
            float px = cx == 0 ? rx : rx - 1.0F, py = cy == 0 ? ry : ry - 1.0F, pz = cz == 0 ? rz : rz - 1.0F;
            d[corner] = g[0] * px + g[2] * pz + g[1] * py;
        }
        float ax = smooth(rx), ay = smooth((float) inside);
        return mix(
            smooth(rz),
            mix(ay, mix(ax, d[0], d[1]), mix(ax, d[2], d[3])),
            mix(ay, mix(ax, d[4], d[5]), mix(ax, d[6], d[7]))
        );
    }

    @Test
    void everyBitAgrees() {
        Random random = new Random(7);
        double[] scales = {0.0, 0.013, 0.25, 0.9, 5.3, 684.412, 90000.1};
        for (int round = 0; round < 400; round++) {
            byte[] shuffle = new byte[256];
            for (int i = 0; i < 256; i++) shuffle[i] = (byte) i;
            for (int i = 0; i < 256; i++) {
                int other = i + random.nextInt(256 - i);
                byte held = shuffle[i];
                shuffle[i] = shuffle[other];
                shuffle[other] = held;
            }
            double[] offset = {random.nextDouble() * 256, random.nextDouble() * 256, random.nextDouble() * 256};
            double smear = round % 2 == 0 ? 0 : 0.1 + random.nextDouble() * 8;
            GradientGrid noise = smear == 0
                ? GradientGrid.plain(shuffle, offset[0], offset[1], offset[2])
                : GradientGrid.smeared(shuffle, offset[0], offset[1], offset[2], smear);
            GradientGrid.Box box = new GradientGrid.Box(
                1 + random.nextInt(5), 1 + random.nextInt(50), 1 + random.nextInt(5),
                random.nextInt(60_000_000) - 30_000_000, random.nextInt(400) - 200, random.nextInt(60_000_000) - 30_000_000,
                1 + random.nextInt(4), 1 + random.nextInt(8), 1 + random.nextInt(4)
            );
            double xz = scales[random.nextInt(scales.length)], up = scales[random.nextInt(scales.length)];
            float strength = random.nextFloat() * 3 - 1;
            float[] wanted = new float[box.sizeX() * box.sizeY() * box.sizeZ() + 3];
            for (int i = 0; i < wanted.length; i++) wanted[i] = random.nextFloat();
            float[] found = wanted.clone();
            int i = 0;
            for (int x = 0; x < box.sizeX(); x++) {
                for (int z = 0; z < box.sizeZ(); z++) {
                    for (int y = 0; y < box.sizeY(); y++) {
                        wanted[i++] += strength * point(
                            shuffle, offset, (box.minX() + x * box.stepX()) * xz, (box.minY() + y * box.stepY()) * up,
                            (box.minZ() + z * box.stepZ()) * xz, smear
                        );
                    }
                }
            }
            noise.add(found, box, xz, up, strength);
            assertArrayEquals(wanted, found);
        }
    }
}
