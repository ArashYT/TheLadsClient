package com.thelads.core.v26_2.speed.pacing;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Random;
import org.junit.jupiter.api.Test;

class MotionClockTest {
    private static final long MS = 1_000_000L, START = 1_000 * MS;

    /** Frames every {@code gap} ns that wake up to {@code late} ns late and take 1 ms. */
    private static long[] run(MotionClock clock, int frames, long gap, int late, boolean vsync) {
        Random random = new Random(7);
        long[] shown = new long[frames];
        for (int i = 0; i < frames; i++) {
            long slot = START + i * gap, now = slot + (late == 0 ? 0 : random.nextInt(late));
            clock.begin(now);
            shown[i] = clock.pick(now, vsync);
            clock.present(slot + late + MS);
        }
        return shown;
    }

    @Test void withoutVsyncTheFrameShowsItsBeginning() {
        long[] shown = run(new MotionClock(), 50, 4 * MS, 0, false);
        for (int i = 0; i < shown.length; i++) assertEquals(START + i * 4 * MS, shown[i]);
    }

    @Test void withVsyncTheScatterOfTheWakeUpsStaysOut() {
        long gap = 16 * MS;
        long[] shown = run(new MotionClock(), 300, gap, (int) (2 * MS), true);
        for (int i = 100; i < shown.length; i++) assertEquals(gap, shown[i] - shown[i - 1], 0.25 * MS, "frame " + i);
    }

    @Test void neverGoesBack() {
        MotionClock clock = new MotionClock();
        long first = clock.pick(START, false);
        assertEquals(first, clock.pick(START - 5 * MS, false));
    }

    @Test void aFrameWithATickShowsWhatTheTickCostsLater() {
        MotionClock clock = new MotionClock();
        long now = START;
        for (int i = 0; i < 200; i++, now += 10 * MS) {
            boolean tick = i % 5 == 0;
            clock.begin(now);
            long moment = clock.pick(now, false);
            if (tick) moment = clock.pickForTick();
            if (i > 20) assertEquals(tick ? 3 * MS : 0, moment - now, 1000, "frame " + i);
            clock.present(now + (tick ? 5 : 2) * MS);
        }
    }

    @Test void aLongBreakStartsAnew() {
        MotionClock clock = new MotionClock();
        run(clock, 50, 16 * MS, 0, true);
        long later = START + 60_000 * MS;
        clock.begin(later);
        assertEquals(later, clock.pick(later, true), 8 * MS);
    }

    @Test void drawsNeverOutsideTheTwoTicks() {
        assertEquals(0.5F, MotionMath.between(0.5F, 0, 50));
        assertEquals(0.51F, MotionMath.between(0.5F, 0.5, 50), 1e-6F);
        assertEquals(0, MotionMath.between(0.01F, -5, 50));
        assertTrue(MotionMath.between(0.99F, 30, 50) < 1);
    }

    @Test void aStepWithoutALastFrameIsTheGamesOwn() {
        assertEquals(0.3F, MotionMath.step(Double.NaN, 50, 0.3F));
        assertEquals(0.3F, MotionMath.step(-1, 50, 0.3F));
        assertEquals(0.3F, MotionMath.step(5_000, 50, 0.3F));
        assertEquals(0.1F, MotionMath.step(5, 50, 0.3F), 1e-6F);
    }
}
