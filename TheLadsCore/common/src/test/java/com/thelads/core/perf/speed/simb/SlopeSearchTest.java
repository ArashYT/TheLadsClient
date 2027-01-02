package com.thelads.core.perf.speed.simb;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Random;
import org.junit.jupiter.api.Test;

class SlopeSearchTest {
    /** Every path, as the game does it. */
    private static int everyPath(SlopeSearch.Field field, int cell, int pass, int back, int max) {
        int lowest = SlopeSearch.NONE;
        for (int way = 0; way < 4; way++) {
            if (way == back) continue;
            int to = SlopeSearch.step(cell, way);
            if (!field.passes(cell, way, to)) continue;
            if (field.hole(to)) return pass;
            if (pass < max) lowest = Math.min(lowest, everyPath(field, to, pass + 1, way ^ 2, max));
        }
        return lowest;
    }

    @Test
    void sameStepsAsEveryPath() {
        Random random = new Random(7);
        SlopeSearch search = new SlopeSearch();
        for (int round = 0; round < 20_000; round++) {
            boolean[] walls = new boolean[SlopeSearch.CELLS * 4];
            boolean[] holes = new boolean[SlopeSearch.CELLS];
            double wall = random.nextDouble() * 0.8, hole = random.nextDouble() * 0.15;
            for (int i = 0; i < walls.length; i++) walls[i] = random.nextDouble() < wall;
            for (int i = 0; i < holes.length; i++) holes[i] = random.nextDouble() < hole;
            SlopeSearch.Field field = new SlopeSearch.Field() {
                @Override public boolean passes(int from, int direction, int to) { return !walls[from * 4 + direction]; }
                @Override public boolean hole(int cell) { return holes[cell]; }
            };
            int max = 1 + random.nextInt(4);
            for (int way = 0; way < 4; way++) {
                int start = SlopeSearch.step(SlopeSearch.ORIGIN, way);
                boolean startHole = holes[start];
                holes[start] = false; // a hole right there is distance 0 and never searched
                int wanted = everyPath(field, start, 1, way ^ 2, max);
                assertEquals(wanted, search.steps(field, way, max));
                holes[start] = startHole;
            }
        }
    }

    @Test
    void cellsAndOffsetsAgree() {
        int[] dx = {0, 1, 0, -1}, dz = {-1, 0, 1, 0};
        for (int way = 0; way < 4; way++) {
            int cell = SlopeSearch.step(SlopeSearch.ORIGIN, way);
            assertEquals(dx[way], SlopeSearch.x(cell));
            assertEquals(dz[way], SlopeSearch.z(cell));
            assertEquals(SlopeSearch.ORIGIN, SlopeSearch.step(cell, way ^ 2));
        }
    }
}
