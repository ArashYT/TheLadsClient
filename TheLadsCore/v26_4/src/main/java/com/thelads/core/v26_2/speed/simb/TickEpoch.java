package com.thelads.core.v26_2.speed.simb;

import com.thelads.core.perf.speed.simb.Sample;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A number that changes whenever the answer to "does this chunk run?" can change: at the start of each round of block
 * entity ticks, and when a ticket level, a chunk status or the entity load state changes. Kept answers carry the number
 * they were made under. Zero is never used, so an empty memo never matches.
 */
public final class TickEpoch {
    private static final AtomicInteger NOW = new AtomicInteger(1);
    public static final Sample LEVEL_CHECK = new Sample(64, 256), CHUNK_CHECK = new Sample(64, 256);

    private TickEpoch() {}

    public static int now() { return NOW.get(); }

    public static void bump() {
        if (NOW.incrementAndGet() == 0) NOW.incrementAndGet();
    }
}
