package com.thelads.core.perf.speed.enta;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class SharedCornersTest {
    /** Six faces of four vertices each, every corner used by three faces. */
    @Test
    void boxHasEightCorners() {
        int[][] faces = {{5, 4, 0, 1}, {2, 3, 7, 6}, {0, 4, 7, 3}, {1, 0, 3, 2}, {5, 1, 2, 6}, {4, 5, 6, 7}};
        float[] xyz = new float[72];
        int i = 0;
        for (int[] face : faces) for (int corner : face) {
            xyz[i++] = (corner & 3) == 1 || (corner & 3) == 2 ? 0.25F : -0.25F;
            xyz[i++] = (corner & 2) != 0 ? 0.75F : 0.0F;
            xyz[i++] = corner >= 4 ? 0.125F : -0.125F;
        }
        SharedCorners shared = SharedCorners.of(xyz);
        assertEquals(8 * 3, shared.corners.length);
        assertArrayEquals(xyz, rebuilt(shared));
    }

    @Test
    void flatBoxSharesMore() {
        float[] xyz = {0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 1, 0, 1, 0, 0, 0, 0, 0, 0, 1, 0, 1, 1, 0};
        SharedCorners shared = SharedCorners.of(xyz);
        assertArrayEquals(new int[] {0, 1, 2, 3, 1, 0, 3, 2}, shared.cornerOf);
        assertArrayEquals(xyz, rebuilt(shared));
    }

    @Test
    void negativeZeroIsItsOwnCorner() {
        assertArrayEquals(new int[] {0, 1, 0}, SharedCorners.of(new float[] {0F, 1, 1, -0F, 1, 1, 0F, 1, 1}).cornerOf);
    }

    private static float[] rebuilt(SharedCorners shared) {
        float[] out = new float[shared.cornerOf.length * 3];
        for (int v = 0; v < shared.cornerOf.length; v++) System.arraycopy(shared.corners, shared.cornerOf[v] * 3, out, v * 3, 3);
        return out;
    }
}
