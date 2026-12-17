package com.thelads.core.client;

import java.util.function.LongSupplier;

/** A timer that runs on a monotonic clock, independent of Minecraft and wall-clock changes. {@link #SHARED} feeds the Stopwatch HUD. */
public final class Stopwatch {
    public static final Stopwatch SHARED = new Stopwatch(System::nanoTime);
    private final LongSupplier clock;
    private long accumulated, started;
    private boolean running;
    public Stopwatch(LongSupplier clock) { this.clock = clock; }
    public void toggle() {
        if (running) accumulated += Math.max(0, clock.getAsLong() - started);
        else started = clock.getAsLong();
        running = !running;
    }
    public void reset() { accumulated = 0; started = clock.getAsLong(); }
    public long millis() { return (accumulated + (running ? Math.max(0, clock.getAsLong() - started) : 0)) / 1_000_000; }
    public boolean running() { return running; }
}
