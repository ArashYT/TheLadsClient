package com.thelads.core.v26_2.speed.pacing;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Random;
import org.junit.jupiter.api.Test;

class MouseFlowTest {
    private static final long MS = 1_000_000L, START = 1_000 * MS;

    @Test void aSlowMouseTurnsEveryFrameByTheSame() {
        MouseFlow flow = new MouseFlow(); // 125 reports and 250 frames a second
        for (int frame = 0; frame < 400; frame++) {
            long now = START + frame * 4 * MS;
            if (frame % 2 == 0) flow.add(now, 2, -4, 4 * MS);
            flow.take(now);
            if (frame > 50) {
                assertEquals(1, flow.takenX, 1e-3, "frame " + frame);
                assertEquals(-2, flow.takenY, 1e-3, "frame " + frame);
            }
        }
    }

    @Test void nothingIsAddedOrLost() {
        MouseFlow flow = new MouseFlow();
        Random random = new Random(3);
        double sentX = 0, sentY = 0, gotX = 0, gotY = 0;
        long now = START;
        for (int i = 0; i < 20_000; i++) {
            now += random.nextInt((int) (3 * MS));
            int x = random.nextInt(21) - 10, y = random.nextInt(21) - 10;
            flow.add(now, x, y, 5 * MS);
            sentX += x;
            sentY += y;
            // Sometimes nobody takes for longer than there is room for.
            if (i % 5_000 > 1_000 && random.nextInt(3) == 0) {
                flow.take(now - random.nextInt((int) MS));
                gotX += flow.takenX;
                gotY += flow.takenY;
            }
        }
        flow.take(now + 100 * MS);
        assertEquals(sentX, gotX + flow.takenX, 1e-6);
        assertEquals(sentY, gotY + flow.takenY, 1e-6);
        assertFalse(flow.pending());
    }

    @Test void theFirstReportsComeAtOnce() {
        MouseFlow flow = new MouseFlow(); // no rhythm known yet: no delay
        flow.add(START, 5, 6, 4 * MS);
        flow.take(START);
        assertEquals(5, flow.takenX);
        assertEquals(6, flow.takenY);
    }

    @Test void neverTakesBack() {
        MouseFlow flow = new MouseFlow();
        for (int i = 0; i < 20; i++) flow.add(START + i * 8 * MS, 1, 1, 4 * MS);
        flow.take(START + 19 * 8 * MS + 4 * MS);
        flow.take(START);
        assertEquals(0, flow.takenX);
        flow.take(START + 20 * 8 * MS);
        assertEquals(0.5, flow.takenX, 1e-3);
    }

    @Test void clearForgetsWhatIsWaiting() {
        MouseFlow flow = new MouseFlow();
        for (int i = 0; i < 20; i++) flow.add(START + i * 8 * MS, 1, 1, 4 * MS);
        assertTrue(flow.pending());
        flow.clear();
        flow.take(START + 1_000 * MS);
        assertEquals(0, flow.takenX);
    }

    @Test void measuresTheRhythm() {
        MouseFlow flow = new MouseFlow();
        for (int i = 0; i < 100; i++) flow.add(START + i * MS, 1, 0, 4 * MS);
        assertEquals(MS, flow.interval(), 1);
    }
}
