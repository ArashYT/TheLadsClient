package com.thelads.core.v26_2.speed.join;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.perf.speed.SpeedGate;
import java.util.concurrent.TimeUnit;

/**
 * Method by vancevoj (Antimatter), rebuilt for Lads: decides whether terrain that is uploaded now belongs to the first view
 * of a world. That view opens when the client starts waiting for the world and ends shortly after the wait is over.
 *
 * <p>The loading screen ends once the player's own section is visible enough, and the "player loaded" packet follows it. So
 * leaving out the fade also moves that packet, and the server gate is asked here although the feature is not marked network.
 */
public final class FirstView {
    private static final long LONGEST_WAIT = TimeUnit.SECONDS.toNanos(30), AFTERWARDS = TimeUnit.SECONDS.toNanos(3);

    private enum Phase { CLOSED, WAITING, ARRIVED }

    private record Window(Phase phase, long end) {}

    private static volatile Window window = new Window(Phase.CLOSED, 0);

    private FirstView() {}

    public static void waiting() {
        window = new Window(Phase.WAITING, System.nanoTime() + LONGEST_WAIT);
    }

    /** Asked again and again while the screen closes; only the first time counts. */
    public static void arrived() {
        if (window.phase == Phase.WAITING) window = new Window(Phase.ARRIVED, System.nanoTime() + AFTERWARDS);
    }

    public static boolean open() {
        Window w = window;
        return w.phase != Phase.CLOSED && System.nanoTime() - w.end < 0 && SpeedFeature.JOIN_FIRST_VIEW.on() && SpeedGate.allowed();
    }
}
