package com.thelads.core.v26_2.speed.pacing;

import static org.junit.jupiter.api.Assertions.*;

import com.thelads.core.v26_2.speed.pacing.SpeedGovernor.Verdict;
import org.junit.jupiter.api.Test;

class FrameBudgetTest {
    private static final long MS = 1_000_000L;
    private long now = 1_000 * MS;

    private void frames(FrameBudget b, int count, long work, long swap, long wait, boolean vsync, long charge) {
        for (int i = 0; i < count; i++) {
            b.begin(now, vsync);
            b.charge(charge);
            b.submit(now += work + charge);
            b.present(now += swap);
            now += wait;
        }
        b.begin(now, vsync);
    }

    @Test void knowsNothingAtFirst() {
        FrameBudget b = new FrameBudget();
        frames(b, 3, 2 * MS, 0, 10 * MS, false, 0);
        assertEquals(Verdict.WARMING, b.verdict());
        assertEquals(FrameBudget.LEAST, b.budget());
    }

    @Test void aCappedFrameLendsItsWait() {
        FrameBudget b = new FrameBudget();
        frames(b, 50, 2 * MS, 0, 8 * MS, false, 0);
        assertEquals(Verdict.IDLE, b.verdict());
        assertEquals(5 * MS, b.budget(), 0.1 * MS); // half a frame at most
    }

    @Test void theSwapIsRoomOnlyWithVsync() {
        FrameBudget without = new FrameBudget(), with = new FrameBudget();
        frames(without, 50, 2 * MS, 8 * MS, 0, false, 0);
        frames(with, 50, 2 * MS, 8 * MS, 0, true, 0);
        assertEquals(0.5 * MS, without.budget(), 0.1 * MS);
        assertTrue(with.budget() > 4 * MS);
    }

    @Test void lessRoomIsBelievedQuicklyMoreSlowly() {
        FrameBudget b = new FrameBudget();
        frames(b, 50, 2 * MS, 0, 8 * MS, false, 0);
        frames(b, 5, 10 * MS, 0, 0, false, 0);
        assertTrue(b.budget() < MS);
        frames(b, 5, 2 * MS, 0, 8 * MS, false, 0);
        assertTrue(b.budget() < 3 * MS);
    }

    @Test void chargedWorkIsNotTheFramesOwn() {
        FrameBudget b = new FrameBudget();
        frames(b, 50, 5 * MS, 0, 0, false, 5 * MS);
        assertEquals(Verdict.BALANCED, b.verdict()); // 5 of 10 ms; with the charge it would be 10 of 10
        long budget = b.budget();
        b.charge(budget / 2);
        assertEquals(budget - budget / 2, b.remaining());
        b.charge(budget);
        assertEquals(0, b.remaining());
    }

    @Test void saysWhatLimits() {
        FrameBudget b = new FrameBudget();
        frames(b, 50, 9 * MS, MS, 0, false, 0);
        assertEquals(Verdict.CPU_BOUND, b.verdict());
        b.gpu(10 * MS);
        frames(b, 50, 3 * MS, 7 * MS, 0, false, 0);
        assertEquals(Verdict.GPU_BOUND, b.verdict());
    }
}
