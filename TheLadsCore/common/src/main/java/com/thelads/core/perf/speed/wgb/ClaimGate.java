package com.thelads.core.perf.speed.wgb;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Lets jobs that share nothing run side by side, and keeps every other pair in the order they came in.
 *
 * <p>A job names the chunks it writes, the chunks it only reads, and the structures it changes. It starts once every earlier
 * job it clashes with has run. No thread ever waits here, and a job only ever waits for earlier ones, so it cannot deadlock.
 */
public final class ClaimGate {
    private static final long[] NONE = {};

    /** What one job touches, each as packed chunk positions. {@code starts} are structure starts, a separate space. */
    public record Claims(long[] writes, long[] reads, long[] starts) {
        public static Claims writing(long... writes) {
            return new Claims(writes, NONE, NONE);
        }
    }

    private static final class Job<T> {
        final Claims claims;
        final boolean pooled;
        final Supplier<CompletableFuture<T>> body;
        final CompletableFuture<T> result = new CompletableFuture<>();
        final List<Job<?>> followers = new ArrayList<>(4);
        int waitingFor;

        Job(Claims claims, boolean pooled, Supplier<CompletableFuture<T>> body) {
            this.claims = claims;
            this.pooled = pooled;
            this.body = body;
        }
    }

    private final Executor pool;
    private final Consumer<Throwable> onFailure;
    // All below: only under `this`.
    private final Map<Long, List<Job<?>>> writers = new HashMap<>(), readers = new HashMap<>(), changers = new HashMap<>();
    private volatile int open;

    /** @param onFailure told when a job's body threw; the job's future fails with the same throwable */
    public ClaimGate(Executor pool, Consumer<Throwable> onFailure) {
        this.pool = pool;
        this.onFailure = onFailure;
    }

    /** Whether any job has not run yet. */
    public boolean busy() {
        return open > 0;
    }

    /**
     * Runs {@code body} once nothing earlier clashes with {@code claims}. The claims end when the body returns, not when its
     * future completes.
     *
     * @param pooled run on the pool even when nothing is in the way; otherwise such a job runs right here
     */
    public <T> CompletableFuture<T> submit(Claims claims, boolean pooled, Supplier<CompletableFuture<T>> body) {
        Job<T> job = new Job<>(claims, pooled, body);
        boolean free;
        synchronized (this) {
            Set<Job<?>> before = Collections.newSetFromMap(new IdentityHashMap<>());
            collect(writers, claims.writes, before);
            collect(readers, claims.writes, before);
            collect(writers, claims.reads, before);
            collect(changers, claims.starts, before);
            for (Job<?> earlier : before) earlier.followers.add(job);
            job.waitingFor = before.size();
            free = before.isEmpty();
            add(writers, claims.writes, job);
            add(readers, claims.reads, job);
            add(changers, claims.starts, job);
            open++;
        }
        if (free) {
            if (pooled) toPool(job);
            else run(job);
        }
        return job.result;
    }

    private void toPool(Job<?> job) {
        try {
            pool.execute(() -> run(job));
        } catch (RejectedExecutionException closing) {
            run(job);
        }
    }

    private <T> void run(Job<T> job) {
        CompletableFuture<T> inner = null;
        Throwable thrown = null;
        try {
            inner = job.body.get();
        } catch (Throwable t) {
            thrown = t;
        }
        List<Job<?>> ready = release(job);
        try {
            for (Job<?> next : ready) toPool(next);
        } finally {
            if (thrown != null) {
                try {
                    onFailure.accept(thrown);
                } finally {
                    job.result.completeExceptionally(thrown);
                }
            } else if (inner == null) {
                job.result.complete(null);
            } else {
                inner.whenComplete((value, error) -> {
                    if (error != null) job.result.completeExceptionally(error);
                    else job.result.complete(value);
                });
            }
        }
    }

    private synchronized List<Job<?>> release(Job<?> job) {
        remove(writers, job.claims.writes, job);
        remove(readers, job.claims.reads, job);
        remove(changers, job.claims.starts, job);
        open--;
        List<Job<?>> ready = new ArrayList<>(job.followers.size());
        for (Job<?> follower : job.followers) if (--follower.waitingFor == 0) ready.add(follower);
        job.followers.clear();
        return ready;
    }

    private static void collect(Map<Long, List<Job<?>>> map, long[] keys, Set<Job<?>> into) {
        for (long key : keys) {
            List<Job<?>> jobs = map.get(key);
            if (jobs != null) into.addAll(jobs);
        }
    }

    private static void add(Map<Long, List<Job<?>>> map, long[] keys, Job<?> job) {
        for (long key : keys) map.computeIfAbsent(key, k -> new ArrayList<>(2)).add(job);
    }

    private static void remove(Map<Long, List<Job<?>>> map, long[] keys, Job<?> job) {
        for (long key : keys) {
            List<Job<?>> jobs = map.get(key);
            if (jobs == null) continue;
            jobs.remove(job);
            if (jobs.isEmpty()) map.remove(key);
        }
    }
}
