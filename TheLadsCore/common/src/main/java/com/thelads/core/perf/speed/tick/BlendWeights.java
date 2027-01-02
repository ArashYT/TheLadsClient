package com.thelads.core.perf.speed.tick;

/** How much each of the six biome samples along one axis counts: the binomial curve 1 4 6 4 1, slid by the place in between. */
public final class BlendWeights {
    public static final int SAMPLES = 6;
    private static final double[] CURVE = {0, 1, 4, 6, 4, 1, 0};

    private BlendWeights() {}

    /** @param offset how far the camera is past the sample in the middle, 0 to 1 */
    public static void fill(double offset, double[] weights) {
        for (int i = 0; i < SAMPLES; i++) weights[i] = CURVE[i + 1] + offset * (CURVE[i] - CURVE[i + 1]);
    }
}
