package com.thelads.core.v26_2.speed.join;

import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Method by vancevoj (Antimatter), rebuilt for Lads: the searches for stronghold places run here, not on the game's shared
 * workers, where small tasks the opening world waits for would stand in line behind all of them. Each search is a pure
 * function of inputs fixed before it is queued and vanilla joins the results in its own order, so the places stay the same.
 *
 * <p>Few and slightly lower threads while nobody needs the places; whoever does wait raises their number and helps.
 * Threads end when the queue is empty.
 */
public final class RingPool implements Executor {
    private static final int CPUS = Runtime.getRuntime().availableProcessors();
    public static final RingPool INSTANCE = new RingPool(Math.max(1, CPUS / 4), Math.max(1, CPUS - 2));

    private final Queue<Runnable> queue = new ConcurrentLinkedQueue<>();
    private final AtomicInteger live = new AtomicInteger();
    private final int quiet, urgent;

    RingPool(int quiet, int urgent) {
        this.quiet = quiet;
        this.urgent = Math.max(quiet, urgent);
    }

    @Override
    public void execute(Runnable search) {
        queue.add(search);
        try {
            addWorker(quiet);
        } catch (Throwable t) { // no thread to be had: here and now, unless a worker already took it
            if (queue.remove(search)) search.run();
        }
    }

    /** For a caller about to wait for {@code places}: has the rest done quickly, and does a part of it itself. */
    public void help(CompletableFuture<?> places) {
        try {
            while (!places.isDone() && addWorker(urgent)) {}
        } catch (Throwable ignored) { // fewer helpers, the loop below still gets through the queue
        }
        Runnable search;
        while (!places.isDone() && (search = queue.poll()) != null) search.run();
    }

    /** False when there are enough workers or nothing is queued. */
    private boolean addWorker(int limit) {
        int n;
        do {
            n = live.get();
            if (n >= limit || queue.isEmpty()) return false;
        } while (!live.compareAndSet(n, n + 1));
        try {
            Thread worker = new Thread(this::work, "Lads stronghold search");
            worker.setDaemon(true);
            worker.setPriority(Thread.NORM_PRIORITY - 1);
            worker.start();
            return true;
        } catch (Throwable t) {
            live.decrementAndGet();
            throw t;
        }
    }

    private void work() {
        try {
            for (Runnable search; (search = queue.poll()) != null; ) search.run();
        } finally {
            live.decrementAndGet();
            addWorker(quiet); // something may have been queued after the last look, when this thread still counted
        }
    }
}
