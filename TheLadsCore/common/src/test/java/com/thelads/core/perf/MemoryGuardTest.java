package com.thelads.core.perf;

import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryType;
import java.lang.management.MemoryUsage;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Collections;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MemoryGuardTest {
    private long now = 1_000_000L;
    private long used = 0;
    private long postGcUsed = -1L;
    private final long max = 1000;
    private int trims;
    private int cleared;

    private MemoryGuard guard() {
        MemoryGuard g = new MemoryGuard(new MemoryGuard.Heap() {
            public long used() { return used; }
            public long max() { return max; }
            public long postGcUsed() { return postGcUsed; }
        }, new MemoryGuard.Clock() {
            public long millis() { return now; }
        });
        g.add("a", () -> trims++);
        g.add("b", () -> { throw new IllegalStateException("broken cache"); });
        g.add("c", () -> trims++);
        g.addLevelBound("level", () -> cleared++);
        return g;
    }

    private static MemoryPoolMXBean fakePool(MemoryType type, MemoryUsage usage, MemoryUsage collectionUsage) {
        return (MemoryPoolMXBean) Proxy.newProxyInstance(
            MemoryPoolMXBean.class.getClassLoader(),
            new Class<?>[] { MemoryPoolMXBean.class },
            (proxy, method, args) -> {
                switch (method.getName()) {
                    case "getType": return type;
                    case "getUsage": return usage;
                    case "getCollectionUsage": return collectionUsage;
                    case "getName": return "fake-" + type;
                    default: return null;
                }
            });
    }

    @Test
    void firstCallOnlyStartsTheClock() {
        MemoryGuard g = guard();
        used = 990;
        assertEquals(0, g.check());
        assertEquals(0, trims);
    }

    @Test
    void trimsOnlyAfterIntervalAndAboveThreshold() {
        MemoryGuard g = guard();
        g.check();
        used = 851;
        now += MemoryGuard.CHECK_INTERVAL_MS - 1;
        assertEquals(0, g.check());
        now += 1;
        assertEquals(2, g.check()); // the broken cache is skipped, the others still run
        assertEquals(2, trims);
    }

    @Test
    void belowOrAtThresholdDoesNothing() {
        MemoryGuard g = guard();
        g.check();
        used = 850;
        now += MemoryGuard.CHECK_INTERVAL_MS;
        assertEquals(0, g.check());
        assertEquals(0, trims);
    }

    @Test
    void rateLimitedToOneTrimPerTwoMinutes() {
        MemoryGuard g = guard();
        g.check();
        used = 900;
        now += MemoryGuard.CHECK_INTERVAL_MS;
        assertEquals(2, g.check());
        for (long t = MemoryGuard.CHECK_INTERVAL_MS; t < MemoryGuard.TRIM_COOLDOWN_MS; t += MemoryGuard.CHECK_INTERVAL_MS) {
            now += MemoryGuard.CHECK_INTERVAL_MS;
            assertEquals(0, g.check());
        }
        now += MemoryGuard.CHECK_INTERVAL_MS;
        assertEquals(2, g.check());
        assertEquals(4, trims);
    }

    @Test
    void levelChangeClearsLevelCachesWithoutGc() {
        MemoryGuard g = guard();
        assertEquals(1, g.clearLevelBound(false));
        assertEquals(1, cleared);
    }

    @Test
    void postGcBelowThresholdSkipsTrimEvenWhenRawHeapHigh() {
        MemoryGuard g = guard();
        g.check();
        used = 950;       // raw heap spiked by uncollected young-gen garbage
        postGcUsed = 600; // live set after GC is healthy (60%)
        now += MemoryGuard.CHECK_INTERVAL_MS;
        assertEquals(0, g.check());
        assertEquals(0, trims);
    }

    @Test
    void postGcAboveThresholdTriggersTrim() {
        MemoryGuard g = guard();
        g.check();
        used = 920;
        postGcUsed = 851; // live set after GC exceeds 85%
        now += MemoryGuard.CHECK_INTERVAL_MS;
        assertEquals(2, g.check());
        assertEquals(2, trims);
    }

    @Test
    void unavailablePostGcFallsBackToRawHeap() {
        MemoryGuard g = guard();
        g.check();
        used = 900;
        postGcUsed = -1L; // no collection usage reported yet
        now += MemoryGuard.CHECK_INTERVAL_MS;
        assertEquals(2, g.check());
        assertEquals(2, trims);
    }

    @Test
    void postGcHeapUsedIgnoresNonHeapAndExcludesEdenGarbage() {
        MemoryPoolMXBean eden = fakePool(MemoryType.HEAP,
            new MemoryUsage(100, 400, 400, -1),   // 400MB raw young garbage
            new MemoryUsage(100, 0, 400, -1));    // 0MB after young GC
        MemoryPoolMXBean survivor = fakePool(MemoryType.HEAP,
            new MemoryUsage(0, 30, 30, -1),
            new MemoryUsage(0, 30, 30, -1));
        MemoryPoolMXBean oldGen = fakePool(MemoryType.HEAP,
            new MemoryUsage(100, 500, 600, 1000),
            new MemoryUsage(100, 420, 600, 1000));
        MemoryPoolMXBean metaspace = fakePool(MemoryType.NON_HEAP,
            new MemoryUsage(10, 200, 200, -1),
            new MemoryUsage(10, 200, 200, -1));

        assertEquals(450L, MemoryGuard.postGcHeapUsed(Arrays.asList(eden, survivor, oldGen, metaspace)));
    }

    @Test
    void postGcHeapUsedReturnsNegativeWhenNoPoolCollected() {
        MemoryPoolMXBean eden = fakePool(MemoryType.HEAP,
            new MemoryUsage(100, 300, 300, -1),
            new MemoryUsage(100, 0, 0, -1));
        MemoryPoolMXBean oldGen = fakePool(MemoryType.HEAP,
            new MemoryUsage(100, 200, 300, 1000),
            null);

        assertEquals(-1L, MemoryGuard.postGcHeapUsed(Arrays.asList(eden, oldGen)));
        assertEquals(-1L, MemoryGuard.postGcHeapUsed(Collections.<MemoryPoolMXBean>emptyList()));
    }

    @Test
    void postGcHeapUsedIncludesUncollectedOldGenOnceYoungGcRuns() {
        MemoryPoolMXBean eden = fakePool(MemoryType.HEAP,
            new MemoryUsage(100, 350, 400, -1),
            new MemoryUsage(100, 0, 400, -1));    // young GC ran -> Eden post-GC = 0
        MemoryPoolMXBean survivor = fakePool(MemoryType.HEAP,
            new MemoryUsage(0, 25, 25, -1),
            new MemoryUsage(0, 25, 25, -1));
        MemoryPoolMXBean oldGen = fakePool(MemoryType.HEAP,
            new MemoryUsage(100, 840, 900, 1000),
            new MemoryUsage(100, 0, 0, 1000));    // Old Gen not collected yet

        assertEquals(865L, MemoryGuard.postGcHeapUsed(Arrays.asList(eden, survivor, oldGen)));
    }
}
