package com.thelads.core.v26_2.speed.pacing;

import com.mojang.blaze3d.systems.TimerQuery;
import com.thelads.core.perf.speed.SpeedFeature;

/**
 * pacing.governor: how much extra work (uploads, frees) the render thread can do in this frame without making it late, and what
 * limits the frame rate. Ask {@link #remainingNanos()} before a piece of work and tell {@link #charge} what it took. Render
 * thread only, but {@link #verdict()} can be read from anywhere. With the feature off there is a small fixed budget in
 * every frame, so waiting work always gets done, and no verdict.
 */
public final class SpeedGovernor {
    /** IDLE: a cap or VSync leaves time over. WARMING: nothing known yet. */
    public enum Verdict { WARMING, IDLE, GPU_BOUND, CPU_BOUND, BALANCED }

    private static final FrameBudget FRAMES = new FrameBudget();
    /** One request keeps the card timer running for this many frames. */
    private static final int TIMER_FRAMES = 300;
    private static volatile Verdict verdict = Verdict.WARMING;
    private static volatile int timerFrames;
    private static TimerQuery timer;
    private static int timed;
    private static double gpu;

    private SpeedGovernor() {}

    /** The whole budget of this frame for extra work. */
    public static long budgetNanos() {
        return SpeedFeature.PACING_GOVERNOR.on() ? FRAMES.budget() : FrameBudget.LEAST;
    }

    /** What is left of it. */
    public static long remainingNanos() {
        return SpeedFeature.PACING_GOVERNOR.on() ? FRAMES.remaining() : FrameBudget.LEAST;
    }

    public static void charge(long nanos) {
        FRAMES.charge(nanos);
    }

    public static Verdict verdict() {
        return SpeedFeature.PACING_GOVERNOR.on() ? verdict : Verdict.WARMING;
    }

    /**
     * Measure the graphics card too, for some seconds; call again to go on. Without it GPU_BOUND is never the answer: the timer
     * is not free, so it runs only while somebody needs the difference.
     */
    public static void wantGpuTime() {
        timerFrames = TIMER_FRAMES;
    }

    /** Nanoseconds the card works on a frame, 0 if not known. */
    public static double gpuNanos() {
        return gpu;
    }

    public static void begin(boolean vsync) {
        if (!SpeedFeature.PACING_GOVERNOR.on()) return;
        if (timerFrames <= 0 && gpu != 0) {
            gpu = 0;
            timed = 0;
        }
        FRAMES.gpu(gpu);
        FRAMES.begin(System.nanoTime(), vsync);
        verdict = FRAMES.verdict();
    }

    /** The picture is about to be drawn: start the timer if it is wanted and its last answer is there. */
    public static void drawing() {
        if (timerFrames <= 0 || !SpeedFeature.PACING_GOVERNOR.on()) return;
        timerFrames--;
        try {
            if (timer == null) timer = new TimerQuery();
            if (timer.getStatus() != TimerQuery.Status.NOT_RECORDING) return;
            // The query's own answer is the mean of its last three frames: the fourth start is the first with three.
            if (timed >= 3) gpu = gpu == 0 ? timer.get() : gpu + 0.1 * (timer.get() - gpu);
            timer.beginProfile();
            timed++;
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.PACING_GOVERNOR, t);
        }
    }

    public static void submit() {
        try {
            // Also with the feature just switched off: a started timer has to end in its own frame.
            if (timer != null && timer.getStatus() == TimerQuery.Status.STARTED) timer.endProfile();
        } catch (Throwable t) {
            timer = null;
            SpeedFeature.fail(SpeedFeature.PACING_GOVERNOR, t);
        }
        FRAMES.submit(System.nanoTime());
    }

    public static void present() {
        FRAMES.present(System.nanoTime());
    }
}
