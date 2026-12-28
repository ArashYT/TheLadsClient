package com.thelads.core.perf;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class FastCloseTest {
    @AfterEach
    void restoreProps() {
        System.clearProperty(FastClose.PROP);
    }

    @Test
    void onUnlessKilled() {
        assertTrue(FastClose.on());
        System.setProperty(FastClose.PROP, "false");
        assertFalse(FastClose.on());
    }
}
