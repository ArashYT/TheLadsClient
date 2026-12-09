package com.thelads.core.perf;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

final class LightPollBudgetTest {
    @AfterEach
    void restoreProps() {
        System.clearProperty(LightPollBudget.ENABLED_PROP);
        System.clearProperty(LightPollBudget.BUDGET_MS_PROP);
    }

    @Test
    void drainsFastBurstCompletelyWithinBudget() {
        Deque<Runnable> q = new ArrayDeque<>();
        AtomicLong clock = new AtomicLong(1_000_000L);
        AtomicInteger executed = new AtomicInteger();
        for (int i = 0; i < 120; i++) {
            q.add(() -> {
                executed.incrementAndGet();
                clock.addAndGet(5_000L); // 5 us per update -> 0.6 ms total < 2.5 ms budget
            });
        }

        int ran = LightPollBudget.drain(q, 2_500_000L, clock::get);
        assertEquals(120, ran);
        assertEquals(120, executed.get());
        assertTrue(q.isEmpty());
    }

    @Test
    void stopsOnceTimeBudgetIsExceededAfterVanillaFloor() {
        Deque<Runnable> q = new ArrayDeque<>();
        AtomicLong clock = new AtomicLong(0L);
        for (int i = 0; i < 200; i++) {
            q.add(() -> clock.addAndGet(200_000L)); // 0.2 ms per update -> 2.5 ms fits ~13 updates (checked every 4)
        }

        int ran = LightPollBudget.drain(q, 2_500_000L, clock::get);
        assertTrue(ran >= LightPollBudget.MIN_UPDATES_PER_POLL, "Must honor vanilla floor of 10");
        assertTrue(ran <= 20, "Must stop near 2.5 ms budget, ran=" + ran);
        assertEquals(200 - ran, q.size());
    }

    @Test
    void alwaysRunsMinimumFloorEvenIfEachTaskIsSlow() {
        Deque<Runnable> q = new ArrayDeque<>();
        AtomicLong clock = new AtomicLong(0L);
        for (int i = 0; i < 25; i++) {
            q.add(() -> clock.addAndGet(1_000_000L)); // 1 ms each
        }

        int ran = LightPollBudget.drain(q, 500_000L, clock::get);
        // After 10 tasks, next check is at ran=12 (since check is (ran & 3) == 0 and ran >= 10)
        assertTrue(ran >= LightPollBudget.MIN_UPDATES_PER_POLL);
        assertTrue(ran <= 12);
    }

    @Test
    void flushesAllAtOrAboveVanillaThreshold1000() {
        Deque<Runnable> q = new ArrayDeque<>();
        AtomicLong clock = new AtomicLong(0L);
        for (int i = 0; i < 1005; i++) {
            q.add(() -> clock.addAndGet(1_000_000L));
        }

        int ran = LightPollBudget.drain(q, 500_000L, clock::get);
        assertEquals(1005, ran);
        assertTrue(q.isEmpty());
    }

    @Test
    void respectsKillSwitchAndBudgetClamp() {
        assertTrue(LightPollBudget.isEnabled());
        System.setProperty(LightPollBudget.ENABLED_PROP, "false");
        assertFalse(LightPollBudget.isEnabled());

        assertEquals(2_500_000L, LightPollBudget.budgetNanos());
        System.setProperty(LightPollBudget.BUDGET_MS_PROP, "0.1");
        assertEquals(LightPollBudget.MIN_BUDGET_NANOS, LightPollBudget.budgetNanos());
        System.setProperty(LightPollBudget.BUDGET_MS_PROP, "50");
        assertEquals(LightPollBudget.MAX_BUDGET_NANOS, LightPollBudget.budgetNanos());
        System.setProperty(LightPollBudget.BUDGET_MS_PROP, "3.5");
        assertEquals(3_500_000L, LightPollBudget.budgetNanos());
    }
}
