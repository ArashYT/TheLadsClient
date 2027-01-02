package com.thelads.core.v26_2.speed.pacing;

/**
 * pacing.tickSpread: a frame with a game tick is longer than its neighbours. What the tick does only for the eye waits here
 * for the next frame. At most one piece waits and none is dropped: with a tick in every frame it all runs one frame late.
 */
public final class DeferredWork {
    private Runnable waiting;
    private boolean fromThisFrame;

    /** Takes {@code work} for the next frame; what still waited runs first. */
    public void postpone(Runnable work) {
        runWaiting();
        waiting = work;
        fromThisFrame = true;
    }

    /** Once in every frame, after its ticks. */
    public void frame() {
        if (fromThisFrame) fromThisFrame = false;
        else if (waiting != null) runWaiting();
    }

    private void runWaiting() {
        Runnable work = waiting;
        waiting = null;
        if (work != null) work.run();
    }
}
