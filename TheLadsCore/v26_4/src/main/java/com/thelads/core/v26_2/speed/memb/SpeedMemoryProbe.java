package com.thelads.core.v26_2.speed.memb;

import java.io.IOException;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryType;
import java.lang.management.MemoryUsage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.LoggerFactory;

/** What the JVM itself counts about memory. Reading only: nothing here forces a collection. */
public final class SpeedMemoryProbe {
    private static final AtomicBoolean SCHEDULED = new AtomicBoolean();

    private SpeedMemoryProbe() {}

    /** Logs one report a minute after the first call. */
    public static void titleShown() {
        if (!SCHEDULED.compareAndSet(false, true)) return;
        CompletableFuture.delayedExecutor(60, TimeUnit.SECONDS).execute(
            () -> LoggerFactory.getLogger("TheLadsCore").info("Lads speed memory: {}", report()));
    }

    public static String report() {
        try {
            MemoryUsage heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
            long afterGc = 0, metaspace = 0;
            for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
                MemoryUsage last = pool.getCollectionUsage();
                if (pool.getType() == MemoryType.HEAP && last != null) afterGc += last.getUsed();
                if (pool.getName().equals("Metaspace")) metaspace = pool.getUsage().getUsed();
            }
            long pauses = 0, pauseMillis = 0;
            for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
                // "... Cycles" beans time concurrent work, which does not stop the game.
                if (gc.getName().endsWith("Cycles")) continue;
                pauses += Math.max(0, gc.getCollectionCount());
                pauseMillis += Math.max(0, gc.getCollectionTime());
            }
            double minutes = Math.max(1, ManagementFactory.getRuntimeMXBean().getUptime()) / 60_000.0;
            return String.format(Locale.ROOT,
                "heap %d MB used, %d MB after last GC, %d MB committed; %.1f GC pauses/min (%.0f ms/min); metaspace %d MB; process %s",
                mb(heap.getUsed()), mb(afterGc), mb(heap.getCommitted()), pauses / minutes, pauseMillis / minutes, mb(metaspace), rss());
        } catch (RuntimeException e) {
            return "not readable: " + e;
        }
    }

    private static long mb(long bytes) { return bytes >> 20; }

    /** Resident size, where the system offers it as a file (Linux). */
    private static String rss() {
        Path status = Path.of("/proc/self/status");
        if (!Files.isReadable(status)) return "n/a";
        try {
            for (String line : Files.readAllLines(status)) {
                if (line.startsWith("VmRSS:")) return line.substring(6).trim();
            }
        } catch (IOException e) {
            return "n/a";
        }
        return "n/a";
    }
}
