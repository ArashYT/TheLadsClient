package com.thelads.core.v26_2.speed.quit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class QuitGuardTest {
    @Test void aPoolIsBusyUntilItsLastTaskIsDone() throws Exception {
        for (ExecutorService pool : new ExecutorService[] {Executors.newCachedThreadPool(), Executors.newFixedThreadPool(1), new ForkJoinPool(2)}) {
            assertFalse(QuitGuard.busy(pool));
            CountDownLatch started = new CountDownLatch(1), go = new CountDownLatch(1);
            pool.execute(() -> {
                started.countDown();
                try { go.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            });
            started.await();
            assertTrue(QuitGuard.busy(pool));
            pool.shutdown();
            assertTrue(QuitGuard.busy(pool), "shut down, but a task still runs");
            go.countDown();
            assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));
            assertFalse(QuitGuard.busy(pool));
        }
    }

    @Test void worldStorageAndFileWritesAreSaves() {
        assertTrue(QuitGuard.writes(stack("net.minecraft.world.level.chunk.storage.RegionFile", "flush")));
        assertTrue(QuitGuard.writes(stack("net.minecraft.world.level.storage.LevelStorageSource$LevelStorageAccess", "saveLevelData")));
        assertTrue(QuitGuard.writes(stack("sun.nio.ch.FileChannelImpl", "force")));
        assertFalse(QuitGuard.writes(stack("sun.nio.ch.FileChannelImpl", "read")));
        assertFalse(QuitGuard.writes(stack("java.util.concurrent.locks.LockSupport", "park")));
    }

    private static StackTraceElement[] stack(String type, String method) {
        return new StackTraceElement[] {new StackTraceElement("java.lang.Object", "wait", null, 1), new StackTraceElement(type, method, null, 1)};
    }
}
