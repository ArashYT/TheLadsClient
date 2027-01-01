package com.thelads.core.v26_2.speed.memb;

import java.lang.invoke.VarHandle;
import java.util.function.Function;

/**
 * The game's "two threads write at once" check kept in one field of the guarded object: null is free, a Thread is the
 * writer, a {@code Clash} says somebody came in between. As in the game, both threads end with the same report.
 */
public final class WriterGate {
    private static final class Clash {
        final Thread second = Thread.currentThread();
        private RuntimeException report;
        private boolean done;

        synchronized void publish(RuntimeException made) {
            report = made;
            done = true;
            notifyAll();
        }

        synchronized RuntimeException await() {
            boolean interrupted = false;
            while (!done) {
                try {
                    wait();
                } catch (InterruptedException e) {
                    interrupted = true;
                }
            }
            if (interrupted) Thread.currentThread().interrupt();
            return report != null ? report : new IllegalStateException("Concurrent write, no report could be made");
        }
    }

    private WriterGate() {}

    /** {@code field} is a volatile {@code Object} field of {@code holder}. */
    public static void enter(VarHandle field, Object holder) {
        Thread me = Thread.currentThread();
        while (!field.compareAndSet(holder, (Object) null, (Object) me)) {
            Object current = field.getVolatile(holder);
            if (current == null) continue;
            Clash clash;
            if (current instanceof Clash already) {
                clash = already;
            } else {
                clash = new Clash();
                if (!field.compareAndSet(holder, current, (Object) clash)) continue;
            }
            throw clash.await();
        }
    }

    public static void leave(VarHandle field, Object holder, Function<Thread, RuntimeException> report) {
        Object before = field.getAndSet(holder, (Object) null);
        if (before instanceof Clash clash) {
            RuntimeException made = null;
            try {
                made = report.apply(clash.second);
            } finally {
                clash.publish(made);
            }
            throw made;
        }
    }
}
