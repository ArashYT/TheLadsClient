package com.thelads.core.v26_2.speed.pacing;

/**
 * The sums behind {@link SpeedGovernor}. All of it is measured: how long the processor works on a frame, how long the render
 * thread then waits (the frame cap, the graphics card, with VSync also the screen) and how far frames are apart. Work put
 * into that wait does not make the next frame later. Time in the swap without VSync is not counted as waiting, because on
 * some drivers the card's work happens there.
 */
final class FrameBudget {
    static final long LEAST = 250_000;
    private static final long MOST_LEAST = 1_000_000;
    private static final int WARM_UP = 8;

    private long begun, submitted, presented, charged;
    private int frames;
    private double work, wobble, wait, interval, gpu;
    private long budget = LEAST;
    private SpeedGovernor.Verdict verdict = SpeedGovernor.Verdict.WARMING;

    void begin(long now, boolean vsync) {
        if (begun != 0 && submitted != 0 && presented != 0) learn(now, vsync);
        begun = now;
        submitted = presented = charged = 0;
        budget = frames < WARM_UP ? LEAST : slack();
        verdict = judge();
    }

    void submit(long now) { submitted = now; }

    void present(long now) { presented = now; }

    /** Extra work done because of the budget; it is not the frame's own. */
    void charge(long ns) { charged += Math.max(0, ns); }

    /** What the graphics card worked on a frame; 0: not known. */
    void gpu(double ns) { gpu = ns; }

    private void learn(long now, boolean vsync) {
        double w = Math.max(0, submitted - begun - charged);
        double idle = Math.max(0, now - presented) + (vsync ? Math.max(0, presented - submitted) : 0);
        double length = now - begun;
        if (frames == 0) {
            work = w;
            wait = idle;
            interval = length;
        } else {
            double bounded = bound(w, work);
            wobble += 0.05 * (Math.abs(bounded - work) - wobble);
            work += 0.05 * (bounded - work);
            // Less room is believed quickly, more room has to last.
            wait += (idle < wait ? 0.5 : 0.05) * (idle - wait);
            interval += 0.1 * (bound(length, interval) - interval);
        }
        if (frames < WARM_UP) frames++;
    }

    /** One hitch must not move a mean much. */
    private static double bound(double v, double mean) {
        return mean <= 0 ? v : Math.max(0.5 * mean, Math.min(3 * mean, v));
    }

    private long slack() {
        double reserve = 2 * wobble + 0.05 * interval;
        double least = Math.max(LEAST, Math.min(MOST_LEAST, 0.05 * interval));
        return (long) Math.max(least, Math.min(wait - reserve, 0.5 * interval));
    }

    private SpeedGovernor.Verdict judge() {
        if (frames < WARM_UP || interval <= 0) return SpeedGovernor.Verdict.WARMING;
        if (wait > 0.15 * interval && Math.max(work, gpu) < 0.85 * interval) return SpeedGovernor.Verdict.IDLE;
        if (gpu <= 0) return work > 0.7 * interval ? SpeedGovernor.Verdict.CPU_BOUND : SpeedGovernor.Verdict.BALANCED;
        if (gpu > 1.1 * work) return SpeedGovernor.Verdict.GPU_BOUND;
        return work > 1.1 * gpu ? SpeedGovernor.Verdict.CPU_BOUND : SpeedGovernor.Verdict.BALANCED;
    }

    long budget() { return budget; }

    long remaining() { return Math.max(0, budget - charged); }

    SpeedGovernor.Verdict verdict() { return verdict; }
}
