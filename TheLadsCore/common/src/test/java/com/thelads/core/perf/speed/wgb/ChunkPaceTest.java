package com.thelads.core.perf.speed.wgb;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ChunkPaceTest {
    private final ChunkPace pace = new ChunkPace();

    @Test
    void followsTheCoresBetweenFourAndSixteen() {
        assertEquals(4, pace.limit(4, 1));
        assertEquals(6, pace.limit(4, 4));
        assertEquals(12, pace.limit(4, 8));
        assertEquals(16, pace.limit(4, 32));
        assertEquals(20, pace.limit(20, 8));
    }

    @Test
    void stepsBackWhileTicksRunLate() {
        pace.tick(39_000_000);
        assertEquals(12, pace.limit(4, 8));
        pace.tick(41_000_000);
        assertEquals(4, pace.limit(4, 8));
        pace.tick(30_000_000);
        assertEquals(4, pace.limit(4, 8));
        pace.tick(24_000_000);
        assertEquals(12, pace.limit(4, 8));
    }
}
