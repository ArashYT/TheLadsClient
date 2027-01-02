package com.thelads.core.v26_2.speed.wgb;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.perf.speed.wgb.ChunkPace;

/** How many new chunks each dimension works on at once. */
public final class MoreChunks {
    private static final ChunkPace PACE = new ChunkPace();
    private static final int CORES = Runtime.getRuntime().availableProcessors();

    private MoreChunks() {}

    public static int limit(int vanilla) {
        return SpeedFeature.WORLDGEN_MORE.on() ? PACE.limit(vanilla, CORES) : vanilla;
    }

    public static void tick(long averageNanos) {
        PACE.tick(averageNanos);
    }
}
