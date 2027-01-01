package com.thelads.core.v26_2.speed.pacing;

import com.thelads.core.perf.speed.SpeedFeature;
import java.util.concurrent.ForkJoinPool;
import net.minecraft.util.Util;

/** pacing.limitWorkers: in a world the game's worker pool uses fewer threads, and all of them again outside. Render thread only. */
public final class WorkerLimit {
    private static boolean limited;
    private static int full, set;

    private WorkerLimit() {}

    public static void frame(boolean inWorld) {
        boolean want = inWorld && SpeedFeature.PACING_LIMIT_WORKERS.on();
        if (want == limited) return;
        limited = want;
        try {
            if (!(Util.backgroundExecutor().service() instanceof ForkJoinPool pool)) return;
            if (want) {
                int now = pool.getParallelism(), limit = limitFor(Runtime.getRuntime().availableProcessors());
                set = 0;
                if (now <= limit) return;
                pool.setParallelism(limit);
                full = now;
                set = limit;
            } else if (set != 0 && pool.getParallelism() == set) { // otherwise somebody else decided since
                pool.setParallelism(full);
            }
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.PACING_LIMIT_WORKERS, t);
        }
    }

    static int limitFor(int processors) {
        return processors <= 4 ? 2 : Math.max(4, (processors + 3) / 4);
    }
}
