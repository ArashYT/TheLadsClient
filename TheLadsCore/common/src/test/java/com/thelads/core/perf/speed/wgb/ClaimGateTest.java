package com.thelads.core.perf.speed.wgb;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.thelads.core.perf.speed.wgb.ClaimGate.Claims;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

class ClaimGateTest {
    private static final long[] NO = {};
    /** A pool that runs nothing until told to. */
    private final ArrayDeque<Runnable> queue = new ArrayDeque<>();
    private final List<Throwable> failures = new ArrayList<>();
    private final ClaimGate gate = new ClaimGate(queue::add, failures::add);
    private final List<String> ran = new ArrayList<>();

    private Supplier<CompletableFuture<String>> body(String name) {
        return () -> {
            ran.add(name);
            return CompletableFuture.completedFuture(name);
        };
    }

    private static Claims writes(long... keys) {
        return Claims.writing(keys);
    }

    private static Claims reads(long... keys) {
        return new Claims(NO, keys, NO);
    }

    private static Claims starts(long... keys) {
        return new Claims(NO, NO, keys);
    }

    private void drain() {
        while (!queue.isEmpty()) queue.poll().run();
    }

    @Test
    void jobsThatShareNothingAreAllHandedOut() {
        gate.submit(writes(1, 2), true, body("a"));
        gate.submit(writes(3), true, body("b"));
        gate.submit(new Claims(NO, new long[] {4}, new long[] {1}), true, body("c"));
        assertEquals(3, queue.size());
        assertTrue(gate.busy());
        drain();
        assertFalse(gate.busy());
    }

    @Test
    void clashingJobsKeepTheirOrder() {
        for (Claims[] pair : new Claims[][] {
                {writes(1, 2), writes(2, 3)}, {writes(1), reads(1)}, {reads(1), writes(1)}, {starts(9), starts(8, 9)}}) {
            gate.submit(pair[0], true, body("first"));
            gate.submit(pair[1], true, body("second"));
            assertEquals(1, queue.size());
            drain();
        }
        assertEquals(List.of("first", "second", "first", "second", "first", "second", "first", "second"), ran);
    }

    @Test
    void readersShareAndStartsAreNotChunks() {
        gate.submit(reads(1), true, body("a"));
        gate.submit(reads(1), true, body("b"));
        gate.submit(starts(1), true, body("c"));
        assertEquals(3, queue.size());
    }

    @Test
    void aJobWaitsBehindOneThatIsItselfWaiting() {
        gate.submit(writes(1), true, body("a"));
        gate.submit(writes(1, 2), true, body("b"));
        gate.submit(writes(2), true, body("c"));
        assertEquals(1, queue.size());
        drain();
        assertEquals(List.of("a", "b", "c"), ran);
    }

    @Test
    void anUnpooledFreeJobRunsRightAway() {
        CompletableFuture<String> result = gate.submit(writes(1), false, body("a"));
        assertEquals("a", result.join());
        assertTrue(queue.isEmpty());
        gate.submit(writes(1), true, body("b"));
        assertFalse(gate.submit(writes(1), false, body("c")).isDone());
        drain();
        assertEquals(List.of("a", "b", "c"), ran);
    }

    @Test
    void claimsEndWhenTheBodyReturnsNotWhenItsFutureDoes() {
        CompletableFuture<String> later = new CompletableFuture<>();
        CompletableFuture<String> first = gate.submit(writes(1), true, () -> later);
        CompletableFuture<String> second = gate.submit(writes(1), true, body("b"));
        drain();
        assertFalse(first.isDone());
        assertEquals("b", second.join());
        later.complete("a");
        assertEquals("a", first.join());
    }

    @Test
    void aThrowingBodyFailsItsFutureAndFreesItsClaims() {
        IllegalStateException bad = new IllegalStateException("bad");
        CompletableFuture<String> first = gate.submit(writes(1), true, () -> { throw bad; });
        CompletableFuture<String> second = gate.submit(writes(1), true, body("b"));
        drain();
        assertSame(bad, assertThrows(ExecutionException.class, first::get).getCause());
        assertEquals("b", second.join());
        assertEquals(List.of(bad), failures);
        assertFalse(gate.busy());
    }

    @Test
    void aClosedPoolStillRunsEverything() {
        ClaimGate closed = new ClaimGate(r -> { throw new RejectedExecutionException(); }, failures::add);
        assertEquals("a", closed.submit(writes(1), true, body("a")).join());
        assertFalse(closed.busy());
    }

    /** Many overlapping jobs on real threads give what running them one by one gives. */
    @Test
    void sameResultAsOneByOne() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            int cells = 400, jobs = 4000;
            long[] expected = new long[cells], actual = new long[cells];
            ClaimGate real = new ClaimGate(pool, failures::add);
            Random random = new Random(7);
            List<CompletableFuture<String>> results = new ArrayList<>();
            for (int n = 0; n < jobs; n++) {
                int at = random.nextInt(cells - 5), number = n;
                long[] write = {at + 1, at + 2, at + 3}, read = {at, at + 4};
                mix(expected, write, read, number);
                results.add(real.submit(new Claims(write, read, NO), random.nextInt(4) != 0, () -> {
                    mix(actual, write, read, number);
                    return CompletableFuture.completedFuture("");
                }));
            }
            CompletableFuture.allOf(results.toArray(CompletableFuture[]::new)).get(60, TimeUnit.SECONDS);
            assertArrayEquals(expected, actual);
            assertFalse(real.busy());
            assertTrue(failures.isEmpty());
        } finally {
            pool.shutdownNow();
        }
    }

    private static void mix(long[] cells, long[] write, long[] read, int number) {
        long sum = number;
        for (long r : read) sum = sum * 31 + cells[(int) r];
        for (long w : write) cells[(int) w] = cells[(int) w] * 17 + sum;
    }
}
