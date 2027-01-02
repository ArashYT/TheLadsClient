package com.thelads.core.perf.speed.wga;

/**
 * Adds one layer of the game's gradient noise to a box of evenly spaced points, bit for bit the numbers of the game's own loop:
 * the same float operations in the same order. What it saves: everything that depends on the height alone (place, smoothing and
 * which noise cell) is worked out once for the box instead of once per column, the cell's corners on the x side once per row of
 * columns, and gradients are read as plain numbers.
 *
 * <p>Holds the shuffle table of one noise and never changes, so threads can share it.
 */
public final class GradientGrid {
    private static final float[] GX = {1, -1, 1, -1, 1, -1, 1, -1, 0, 0, 0, 0, 1, 0, -1, 0};
    private static final float[] GY = {1, 1, -1, -1, 0, 0, 0, 0, 1, -1, 1, -1, 1, -1, 1, -1};
    private static final float[] GZ = {0, 0, 0, 0, 1, 1, -1, -1, 1, 1, -1, -1, 0, 1, 0, -1};
    private static final double TURN = 3.3554432E7;
    private static final double HALF_TURN = Math.nextDown(1.6777216E7);
    private static final ThreadLocal<Heights> HEIGHTS = ThreadLocal.withInitial(Heights::new);

    /** The box of points: how many, where the first one is and how far apart, in blocks. Values run over y, then z, then x. */
    public record Box(int sizeX, int sizeY, int sizeZ, int minX, int minY, int minZ, int stepX, int stepY, int stepZ) { }

    private final int[] shuffle = new int[256];
    private final double offsetX, offsetY, offsetZ;
    private final boolean smeared;
    private final double smear;

    private GradientGrid(byte[] shuffle, double offsetX, double offsetY, double offsetZ, boolean smeared, double smear) {
        for (int i = 0; i < 256; i++) this.shuffle[i] = shuffle[i] & 255;
        this.offsetX = offsetX;
        this.offsetY = offsetY;
        this.offsetZ = offsetZ;
        this.smeared = smeared;
        this.smear = smear;
    }

    public static GradientGrid plain(byte[] shuffle, double offsetX, double offsetY, double offsetZ) {
        return new GradientGrid(shuffle, offsetX, offsetY, offsetZ, false, 0.0);
    }

    /** The old terrain noise, whose gradients see the height in steps of {@code smear}. */
    public static GradientGrid smeared(byte[] shuffle, double offsetX, double offsetY, double offsetZ, double smear) {
        return new GradientGrid(shuffle, offsetX, offsetY, offsetZ, true, smear);
    }

    private static double wrap(double v) {
        return v >= -HALF_TURN && v < HALF_TURN ? v : v - Math.floor(v / TURN + 0.5) * TURN;
    }

    private static int floor(double v) {
        return (int) Math.floor(v);
    }

    private static float smooth(float v) {
        return v * v * v * (v * (v * 6.0F - 15.0F) + 10.0F);
    }

    /** What one layer needs to know per height, and the stretches of heights that share a noise cell. One per thread. */
    private static final class Heights {
        private float[] place = new float[0];
        private float[] weight = new float[0];
        private int[] cellFloor = new int[0];
        private int[] cellEnd = new int[0];
        private int[] low0 = new int[0], high0 = new int[0], low1 = new int[0], high1 = new int[0];
        private int cells;

        private void room(int size) {
            if (place.length >= size) return;
            place = new float[size];
            weight = new float[size];
            cellFloor = new int[size];
            cellEnd = new int[size];
            low0 = new int[size];
            high0 = new int[size];
            low1 = new int[size];
            high1 = new int[size];
        }

        private void prepare(GradientGrid noise, Box box, double scale) {
            room(box.sizeY);
            cells = 0;
            for (int i = 0; i < box.sizeY; i++) {
                double asked = (box.minY + i * box.stepY) * scale;
                double y = wrap(asked) + noise.offsetY;
                int floor = floor(y);
                double inside = y - floor;
                weight[i] = smooth((float) inside);
                if (noise.smeared) {
                    double limit = asked >= 0.0 && asked < inside ? asked : inside;
                    place[i] = (float) (inside - floor(limit / noise.smear + 1.0E-7F) * noise.smear);
                } else {
                    place[i] = (float) inside;
                }
                if (cells == 0 || cellFloor[cells - 1] != floor) cellFloor[cells++] = floor;
                cellEnd[cells - 1] = i + 1;
            }
        }
    }

    public void add(float[] values, Box box, double scaleXz, double scaleY, float strength) {
        Heights heights = HEIGHTS.get();
        heights.prepare(this, box, scaleY);
        int[] shuffle = this.shuffle;
        int at = 0;
        for (int ix = 0; ix < box.sizeX; ix++) {
            double x = wrap((box.minX + ix * box.stepX) * scaleXz) + offsetX;
            int floorX = floor(x);
            float fromX = (float) (x - floorX);
            int side0 = shuffle[floorX & 255];
            int side1 = shuffle[floorX + 1 & 255];
            for (int cell = 0; cell < heights.cells; cell++) {
                int floorY = heights.cellFloor[cell];
                heights.low0[cell] = shuffle[side0 + floorY & 255];
                heights.high0[cell] = shuffle[side0 + floorY + 1 & 255];
                heights.low1[cell] = shuffle[side1 + floorY & 255];
                heights.high1[cell] = shuffle[side1 + floorY + 1 & 255];
            }
            for (int iz = 0; iz < box.sizeZ; iz++) {
                double z = wrap((box.minZ + iz * box.stepZ) * scaleXz) + offsetZ;
                int floorZ = floor(z);
                column(heights, values, at, floorZ, fromX, (float) (z - floorZ), strength);
                at += box.sizeY;
            }
        }
    }

    private void column(Heights heights, float[] values, int at, int floorZ, float x, float z, float strength) {
        int[] shuffle = this.shuffle;
        float[] place = heights.place;
        float[] weight = heights.weight;
        float weightX = smooth(x);
        float weightZ = smooth(z);
        float farX = x - 1.0F;
        float farZ = z - 1.0F;
        int i = 0;
        for (int cell = 0; cell < heights.cells; cell++) {
            int corner = heights.low0[cell] + floorZ;
            int g = shuffle[corner & 255] & 15;
            float a = GX[g] * x + GZ[g] * z, aY = GY[g];
            g = shuffle[corner + 1 & 255] & 15;
            float e = GX[g] * x + GZ[g] * farZ, eY = GY[g];

            corner = heights.low1[cell] + floorZ;
            g = shuffle[corner & 255] & 15;
            float b = GX[g] * farX + GZ[g] * z, bY = GY[g];
            g = shuffle[corner + 1 & 255] & 15;
            float f = GX[g] * farX + GZ[g] * farZ, fY = GY[g];

            corner = heights.high0[cell] + floorZ;
            g = shuffle[corner & 255] & 15;
            float c = GX[g] * x + GZ[g] * z, cY = GY[g];
            g = shuffle[corner + 1 & 255] & 15;
            float h = GX[g] * x + GZ[g] * farZ, hY = GY[g];

            corner = heights.high1[cell] + floorZ;
            g = shuffle[corner & 255] & 15;
            float d = GX[g] * farX + GZ[g] * z, dY = GY[g];
            g = shuffle[corner + 1 & 255] & 15;
            float k = GX[g] * farX + GZ[g] * farZ, kY = GY[g];

            for (int end = heights.cellEnd[cell]; i < end; i++) {
                float y = place[i];
                float farY = y - 1.0F;
                float weightY = weight[i];
                float near = mix(weightY, mix(weightX, a + aY * y, b + bY * y), mix(weightX, c + cY * farY, d + dY * farY));
                float far = mix(weightY, mix(weightX, e + eY * y, f + fY * y), mix(weightX, h + hY * farY, k + kY * farY));
                values[at + i] += strength * mix(weightZ, near, far);
            }
        }
    }

    private static float mix(float share, float from, float to) {
        return from + share * (to - from);
    }
}
