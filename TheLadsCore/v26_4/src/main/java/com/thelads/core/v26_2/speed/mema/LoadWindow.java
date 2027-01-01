package com.thelads.core.v26_2.speed.mema;

import java.util.concurrent.CompletableFuture;

/**
 * Keeps tables open only while the game is loading. They start open and close when the first resource reload ends; with
 * {@code everyReload} each later reload opens them again for as long as it runs.
 */
final class LoadWindow {
    private final boolean everyReload;
    private final InternTable<?, ?>[] tables;
    private boolean starting = true;
    private int reloads;

    LoadWindow(boolean everyReload, InternTable<?, ?>... tables) {
        this.everyReload = everyReload;
        this.tables = tables;
    }

    /** Follows a reload that has begun; {@code done} may also end in an error. */
    void follow(CompletableFuture<?> done) {
        if (done == null) return;
        synchronized (this) {
            if (!starting && !everyReload) return;
            reloads++;
            for (InternTable<?, ?> table : tables) table.open();
        }
        done.whenComplete((result, error) -> ended());
    }

    private synchronized void ended() {
        starting = false;
        if (--reloads == 0) {
            for (InternTable<?, ?> table : tables) table.close();
        }
    }
}
