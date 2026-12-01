package com.thelads.core;

import com.thelads.core.modules.ThreadPriorityModule;
import com.thelads.core.config.SliderOption;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ThreadPriorityTest {
    @Test void restoresPriorityAndLeavesUnrelatedThreadsAlone() throws Exception {
        var globalThreads = com.thelads.core.config.ModuleManager.getInstance().getModule("Threads");
        boolean wasGlobalEnabled = globalThreads != null && globalThreads.isEnabled();
        if (globalThreads != null) globalThreads.setEnabled(false);
        var stop = new CountDownLatch(1);
        Runnable wait = () -> { try { stop.await(); } catch (InterruptedException ignored) {} };
        var worker = new Thread(wait, "Worker-LadsPriorityTest"); worker.setPriority(4);
        var unrelated = new Thread(wait, "Unrelated-LadsPriorityTest"); unrelated.setPriority(3);
        var batcher = new Thread(wait, "Chunk Batcher 0"); batcher.setPriority(4); // 1.8.9's chunk worker
        var module = new ThreadPriorityModule();
        worker.start(); unrelated.start(); batcher.start();
        try {
            assertFalse(module.isEnabled());
            var applied = new CountDownLatch(1);
            module.addApplyListener(m -> applied.countDown());
            ((SliderOption)module.getOption("Worker thread priority")).setValue(6);
            module.setEnabled(true);
            assertTrue(applied.await(5, TimeUnit.SECONDS), "ThreadPriorityModule apply event should fire");
            int expected = ThreadPriorityModule.effectivePriority(worker, 6);
            assertEquals(expected, worker.getPriority());
            assertEquals(expected, batcher.getPriority());
            assertEquals(3, unrelated.getPriority());
            module.setEnabled(false);
            assertEquals(4, worker.getPriority());
            assertEquals(4, batcher.getPriority());
        } finally {
            module.setEnabled(false); stop.countDown(); worker.join(); unrelated.join(); batcher.join();
            if (globalThreads != null) globalThreads.setEnabled(wasGlobalEnabled);
        }
    }

    // A slider change (option lock -> module lock) raced the monitor's apply (module lock -> option lock) and froze the game thread.
    @Test void sliderChangesDoNotDeadlockAgainstApply() throws Exception {
        var stop = new CountDownLatch(1);
        // update() only reads a slider when a thread it controls exists; singleplayer's "Server thread" is the one that froze.
        var serverThread = new Thread(() -> { try { stop.await(); } catch (InterruptedException ignored) {} }, "Server thread");
        serverThread.setDaemon(true); serverThread.start();
        var module = new ThreadPriorityModule();
        var slider = (SliderOption)module.getOption("Server thread priority");
        module.setEnabled(true);
        var done = new CountDownLatch(2);
        boolean finished = false;
        try {
            Thread setter = new Thread(() -> { for (int i = 0; i < 2000; i++) slider.setValue(1 + i % 8); done.countDown(); });
            Thread applier = new Thread(() -> { for (int i = 0; i < 2000; i++) module.apply(); done.countDown(); });
            setter.setDaemon(true); applier.setDaemon(true);
            setter.start(); applier.start();
            finished = done.await(30, TimeUnit.SECONDS);
            assertTrue(finished, "slider changes and apply() deadlocked");
        } finally {
            stop.countDown();
            if (finished) module.setEnabled(false); // a deadlocked module would hang onDisable too
        }
    }
}
