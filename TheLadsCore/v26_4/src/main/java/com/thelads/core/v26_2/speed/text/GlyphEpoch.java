package com.thelads.core.v26_2.speed.text;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Goes up whenever a font throws its glyphs away (resource reload, language or font options, closing). Every font does so
 * once when it is made, so 0 means the hook is missing and no layout may be kept.
 */
public final class GlyphEpoch {
    private static final AtomicInteger EPOCH = new AtomicInteger();

    private GlyphEpoch() {}

    public static void bump() { EPOCH.incrementAndGet(); }

    public static int now() { return EPOCH.get(); }
}
