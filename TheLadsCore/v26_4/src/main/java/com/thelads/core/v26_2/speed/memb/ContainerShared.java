package com.thelads.core.v26_2.speed.memb;

import net.minecraft.util.ThreadingDetector;
import net.minecraft.util.ZeroBitStorage;

/** What all block containers can point to together. */
public final class ContainerShared {
    /** Marks a container that is guarded by {@link WriterGate}; does nothing for anyone who calls it directly. */
    public static final ThreadingDetector NO_DETECTOR = new ThreadingDetector("PalettedContainer") {
        @Override
        public void checkAndLock() {}

        @Override
        public void checkAndUnlock() {}
    };

    /** A one-value container's storage holds nothing but its size, and containers come in two sizes. */
    private static final ZeroBitStorage BLOCKS = new ZeroBitStorage(4096), BIOMES = new ZeroBitStorage(64);

    private ContainerShared() {}

    /** Null for any other size. */
    public static ZeroBitStorage empty(int size) {
        return size == 4096 ? BLOCKS : size == 64 ? BIOMES : null;
    }
}
