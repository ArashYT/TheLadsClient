package com.thelads.core.v26_2.speed.boot;

import com.thelads.core.perf.speed.SpeedFeature;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Method by vancevoj (Antimatter), rebuilt for Lads. Whether a block face holds something up depends only on the support
 * shape, the side and the kind of support, and thousands of block states share one shape object: each is worked out once.
 */
public final class ShapeOnce {
    private static final int CHECKS = 64;
    private static final AtomicInteger CHECKED = new AtomicInteger();

    private static volatile IdentityAnswers answers = new IdentityAnswers(15);

    private ShapeOnce() {}

    /** The table, or null when switched off or after loading. */
    public static IdentityAnswers active() {
        return SpeedFeature.BOOT_SHAPE_ONCE.on() ? answers : null;
    }

    /** Whether this kept answer is to be compared with the game's own. */
    public static boolean check() {
        return CHECKED.get() < CHECKS && CHECKED.incrementAndGet() <= CHECKS;
    }

    public static void close() { answers = null; }
}
