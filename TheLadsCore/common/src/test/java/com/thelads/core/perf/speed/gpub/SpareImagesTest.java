package com.thelads.core.perf.speed.gpub;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class SpareImagesTest {
    @Test
    void staysWithinTheLimitAndNeverBelowVanilla() {
        assertEquals(5, SpareImages.count(3, 0));
        assertEquals(5, SpareImages.count(3, 8));
        assertEquals(4, SpareImages.count(3, 4));
        assertEquals(3, SpareImages.count(3, 3));
        assertEquals(3, SpareImages.count(3, 2));
    }
}
