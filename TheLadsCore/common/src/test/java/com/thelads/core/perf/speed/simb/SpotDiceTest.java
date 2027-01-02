package com.thelads.core.perf.speed.simb;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SpotDiceTest {
    @Test
    void sameSpotsAsTheLevel() {
        int value = 123456789;
        int dice = value;
        for (int i = 0; i < 10_000; i++) {
            value = value * 3 + 1013904223;
            int val = value >> 2;
            dice = SpotDice.roll(dice);
            assertEquals(value, dice);
            assertEquals(val & 15, SpotDice.x(dice));
            assertEquals(val >> 16 & 15, SpotDice.y(dice));
            assertEquals(val >> 8 & 15, SpotDice.z(dice));
        }
    }

    @Test
    void sampleTakesTheFirstThenOneInAWhile() {
        Sample sample = new Sample(3, 8);
        int picked = 0;
        for (int i = 0; i < 3; i++) assertTrue(sample.next());
        for (int i = 3; i < 8; i++) assertFalse(sample.next());
        for (int i = 8; i < 72; i++) if (sample.next()) picked++;
        assertEquals(8, picked);
    }
}
