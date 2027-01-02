package com.thelads.core.v26_2.speed.simb;

import java.util.concurrent.atomic.AtomicInteger;

/** Goes up whenever a registry hands out new tags; an ingredient that is a tag may then hold other items. */
public final class TagEpoch {
    private static final AtomicInteger NOW = new AtomicInteger(1);

    private TagEpoch() {}

    public static int now() { return NOW.get(); }

    public static void bump() { NOW.incrementAndGet(); }
}
