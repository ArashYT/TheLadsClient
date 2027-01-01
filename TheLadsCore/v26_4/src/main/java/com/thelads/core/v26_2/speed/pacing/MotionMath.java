package com.thelads.core.v26_2.speed.pacing;

/** Sums of the exact clock, apart from the game so they can be tested. */
public final class MotionMath {
    private MotionMath() {}

    /** How far between two ticks to draw, never outside them: the game's own count decides when a tick happens. */
    public static float between(float residual, double laterMs, float msPerTick) {
        double r = residual + laterMs / msPerTick;
        return r <= 0 ? 0 : Math.min((float) r, Math.nextDown(1.0F));
    }

    /** Ticks in {@code ms} since the last frame; the game's own value if there was no last frame or it is long ago. */
    public static float step(double ms, float msPerTick, float own) {
        return ms >= 0 && ms < 250 ? (float) (ms / msPerTick) : own;
    }
}
