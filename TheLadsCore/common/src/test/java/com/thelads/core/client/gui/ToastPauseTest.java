package com.thelads.core.client.gui;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ToastPauseTest {

    @Test
    void menuHoldsTheToastsAndStopsTheirClock() {
        Object menu = new ToastPause.Menu() {};
        assertFalse(ToastPause.hold(null, 1_000));
        long start = ToastPause.clock(1_000);
        assertTrue(ToastPause.hold(menu, 2_000));
        assertTrue(ToastPause.hold(menu, 60_000));
        assertEquals(start + 1_000, ToastPause.clock(60_000));
        assertFalse(ToastPause.hold(new Object(), 62_000));
        assertEquals(start + 1_000, ToastPause.clock(62_000));
        assertEquals(start + 1_500, ToastPause.clock(62_500));
    }
}
