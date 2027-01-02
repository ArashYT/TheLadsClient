package com.thelads.core.perf.speed.tick;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class BlendWeightsTest {
    @Test
    void slidesAlongTheCurve() {
        double[] weights = new double[BlendWeights.SAMPLES];
        BlendWeights.fill(0, weights);
        assertArrayEquals(new double[] {1, 4, 6, 4, 1, 0}, weights);
        BlendWeights.fill(0.5, weights);
        assertArrayEquals(new double[] {0.5, 2.5, 5, 5, 2.5, 0.5}, weights);
    }

    @Test
    void alwaysAddsUpToSixteen() {
        double[] weights = new double[BlendWeights.SAMPLES];
        for (double offset = 0; offset < 1; offset += 0.03) {
            BlendWeights.fill(offset, weights);
            double sum = 0;
            for (double weight : weights) sum += weight;
            assertEquals(16, sum, 1e-9);
        }
    }
}
