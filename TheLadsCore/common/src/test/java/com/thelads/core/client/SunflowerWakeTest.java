package com.thelads.core.client;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class SunflowerWakeTest {
    @Test
    void readsTheAsleepVersion() {
        assertTrue(SunflowerWake.asleep("Asleep 100"));
        assertFalse(SunflowerWake.asleep("1.21.1"));
        assertFalse(SunflowerWake.asleep(null));
        assertEquals(75, SunflowerWake.bootSeconds("Asleep 75"));
        assertEquals(100, SunflowerWake.bootSeconds("Asleep"));
        assertEquals(100, SunflowerWake.bootSeconds("Asleep soon"));
        assertEquals(100, SunflowerWake.bootSeconds("Asleep -5"));
    }

    @Test
    void encodesHandshakeAndLoginStart() {
        // length 9, id 0, protocol 767 (FF 05), "ab", port 25565, next state 2
        assertArrayEquals(new byte[] {9, 0, (byte) 0xFF, 5, 2, 'a', 'b', 0x63, (byte) 0xDD, 2},
            SunflowerWake.handshake(767, "ab", 25565));
        assertArrayEquals(new byte[] {19, 0, 1, 'x', 0, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 2},
            SunflowerWake.loginStart("x", new UUID(1, 2)));
    }

    @Test
    void theBarRisesAndNeverFills() {
        double last = -1;
        for (int s = 0; s <= 300; s++) {
            double p = SunflowerWake.progress(s, 100);
            assertTrue(p > last && p < 1, "at " + s + " s: " + p);
            last = p;
        }
        assertEquals("1:05", SunflowerWake.clock(65));
    }
}
