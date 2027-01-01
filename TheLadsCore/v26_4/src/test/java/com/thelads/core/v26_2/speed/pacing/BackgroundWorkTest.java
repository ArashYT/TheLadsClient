package com.thelads.core.v26_2.speed.pacing;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class BackgroundWorkTest {
    @Test void postponedWorkRunsInTheNextFrame() {
        DeferredWork work = new DeferredWork();
        List<Integer> ran = new ArrayList<>();
        work.postpone(() -> ran.add(1));
        work.frame();
        assertEquals(List.of(), ran);
        work.frame();
        work.frame();
        assertEquals(List.of(1), ran);
    }

    @Test void withATickInEveryFrameNothingIsDropped() {
        DeferredWork work = new DeferredWork();
        List<Integer> ran = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            int n = i;
            work.postpone(() -> ran.add(n));
            work.frame();
        }
        assertEquals(List.of(0, 1, 2, 3), ran);
        work.frame();
        assertEquals(List.of(0, 1, 2, 3, 4), ran);
    }

    @Test void onlyBackgroundThreadsAreLowered() {
        assertTrue(BackgroundPriority.background("Worker-Main-3"));
        assertTrue(BackgroundPriority.background("IO-Worker-1"));
        for (String name : new String[] {"Render thread", "Server thread", "Sound engine", "Netty Local Client IO #0"}) {
            assertFalse(BackgroundPriority.background(name), name);
        }
    }

    @Test void workersLeftInAWorld() {
        assertEquals(2, WorkerLimit.limitFor(4));
        assertEquals(4, WorkerLimit.limitFor(8));
        assertEquals(4, WorkerLimit.limitFor(16));
        assertEquals(8, WorkerLimit.limitFor(32));
    }
}
