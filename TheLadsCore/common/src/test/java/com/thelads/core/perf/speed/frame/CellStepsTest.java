package com.thelads.core.perf.speed.frame;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class CellStepsTest {
    @Test
    void driftsEastAtFirst() {
        CellSteps steps = new CellSteps();
        steps.at(10, 20, 256, 256);
        assertEquals(11, steps.nextX());
        assertEquals(21, steps.nextZ());
    }

    @Test
    void followsTheLastStep() {
        CellSteps steps = new CellSteps();
        steps.at(10, 20, 256, 256);
        steps.at(9, 20, 256, 256);
        assertEquals(8, steps.nextX());
        assertEquals(21, steps.nextZ());
        steps.at(9, 19, 256, 256);
        assertEquals(8, steps.nextX());
        assertEquals(18, steps.nextZ());
    }

    @Test
    void goesOverTheEdge() {
        CellSteps steps = new CellSteps();
        steps.at(254, 1, 256, 128);
        steps.at(255, 0, 256, 128);
        assertEquals(0, steps.nextX());
        assertEquals(127, steps.nextZ());
        steps.at(0, 127, 256, 128);
        assertEquals(1, steps.nextX());
        assertEquals(126, steps.nextZ());
    }

    @Test
    void aJumpKeepsTheDirection() {
        CellSteps steps = new CellSteps();
        steps.at(100, 100, 256, 256);
        steps.at(99, 100, 256, 256);
        steps.at(200, 50, 256, 256);
        assertEquals(199, steps.nextX());
        assertEquals(51, steps.nextZ());
    }

    @Test
    void shorterWayAround() {
        assertEquals(1, CellSteps.way(255, 0, 256));
        assertEquals(-1, CellSteps.way(0, 255, 256));
        assertEquals(0, CellSteps.way(7, 7, 256));
    }
}
