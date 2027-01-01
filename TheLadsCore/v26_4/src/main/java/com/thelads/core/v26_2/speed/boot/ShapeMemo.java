package com.thelads.core.v26_2.speed.boot;

import com.thelads.core.perf.speed.SpeedFeature;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Method by vancevoj (Antimatter), rebuilt for Lads. While the block states fill their caches at startup the same two shapes
 * are compared again and again; the answer depends on nothing else, so it is kept until loading ends.
 */
public final class ShapeMemo {
    /** Kept answers that are compared with the game's own before the rest is trusted. */
    private static final int CHECKS = 64;
    private static final AtomicInteger CHECKED = new AtomicInteger();
    /** How many state caches this thread is inside of. */
    private static final ThreadLocal<int[]> DEPTH = ThreadLocal.withInitial(() -> new int[1]);

    /** Null once loading has ended. */
    private static volatile IdentityAnswers answers = new IdentityAnswers(15);

    private ShapeMemo() {}

    public static void enter() { DEPTH.get()[0]++; }

    public static void leave() { DEPTH.get()[0]--; }

    /** The table to use on this thread now, or null. */
    public static IdentityAnswers active() {
        IdentityAnswers table = answers;
        return table != null && DEPTH.get()[0] > 0 && SpeedFeature.BOOT_SHAPE_MEMO.on() ? table : null;
    }

    public static boolean open() { return answers != null; }

    public static boolean check() {
        return CHECKED.get() < CHECKS && CHECKED.incrementAndGet() <= CHECKS;
    }

    public static void close() { answers = null; }
}
