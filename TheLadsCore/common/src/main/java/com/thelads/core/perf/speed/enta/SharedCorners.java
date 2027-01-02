package com.thelads.core.perf.speed.enta;

/** Finds which vertices of a model box sit on the same corner, so each corner needs to be placed only once. */
public final class SharedCorners {
    /** For every vertex, the number of its corner; corners are numbered in the order they first appear. */
    public final int[] cornerOf;
    /** x, y, z of every corner. */
    public final float[] corners;

    private SharedCorners(int[] cornerOf, float[] corners) {
        this.cornerOf = cornerOf;
        this.corners = corners;
    }

    /** @param xyz three floats per vertex. Equal means bit for bit, so 0 and -0 stay two corners. */
    public static SharedCorners of(float[] xyz) {
        int vertices = xyz.length / 3;
        int[] cornerOf = new int[vertices];
        float[] corners = new float[vertices * 3];
        int count = 0;
        for (int v = 0; v < vertices; v++) {
            int c = 0;
            while (c < count && !same(xyz, v * 3, corners, c * 3)) c++;
            if (c == count) System.arraycopy(xyz, v * 3, corners, 3 * count++, 3);
            cornerOf[v] = c;
        }
        return new SharedCorners(cornerOf, java.util.Arrays.copyOf(corners, count * 3));
    }

    private static boolean same(float[] a, int i, float[] b, int j) {
        for (int k = 0; k < 3; k++) {
            if (Float.floatToRawIntBits(a[i + k]) != Float.floatToRawIntBits(b[j + k])) return false;
        }
        return true;
    }
}
