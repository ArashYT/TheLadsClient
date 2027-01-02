package com.thelads.core.v26_2.speed.pacing;

import com.thelads.core.config.Module;
import com.thelads.core.config.ModuleManager;
import com.thelads.core.perf.speed.SpeedFeature;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * pacing.threadHygiene: the game's background threads run one step below normal, so the system gives a busy core to the threads
 * that draw, run the world and talk to the server first. Those are never touched. New workers appear all the time, so a
 * quiet thread looks again, often at the start and then every ten seconds. The player's own "Threads" module has the last word
 * on the workers.
 */
public final class BackgroundPriority {
    private static final String[] BACKGROUND = {"Worker-Main-", "Worker-Bootstrap-", "IO-Worker-", "Download-", "Chunk Render Task Executor"};
    private static final int LOWERED = Thread.NORM_PRIORITY - 1;
    /** Threads we lowered and what they had. Only the sweeping thread uses it. */
    private static final Map<Thread, Integer> BEFORE = new WeakHashMap<>();
    private static boolean started;

    private BackgroundPriority() {}

    public static synchronized void start() {
        if (started) return;
        started = true;
        Thread sweeper = new Thread(BackgroundPriority::run, "Lads Speed background priority");
        sweeper.setDaemon(true);
        sweeper.setPriority(Thread.MIN_PRIORITY);
        sweeper.start();
    }

    private static void run() {
        for (int sweep = 0; ; sweep++) {
            try {
                if (SpeedFeature.PACING_THREAD_HYGIENE.on()) lower(playerDecides());
                else restore(playerDecides());
                Thread.sleep(pauseAfter(sweep));
            } catch (InterruptedException e) {
                return;
            } catch (Throwable t) {
                SpeedFeature.fail(SpeedFeature.PACING_THREAD_HYGIENE, t);
                try {
                    restore(false);
                } catch (Throwable ignored) {
                    // nothing left to do
                }
                return;
            }
        }
    }

    static long pauseAfter(int sweep) {
        return sweep < 10 ? 500 : sweep < 40 ? 2_000 : 10_000;
    }

    static boolean background(String name) {
        for (String start : BACKGROUND) if (name.startsWith(start)) return true;
        return false;
    }

    private static boolean playerDecides() {
        ModuleManager modules = ModuleManager.getInstance();
        Module threads = modules == null ? null : modules.getModule("Threads");
        return threads != null && threads.isEnabled();
    }

    private static boolean ours(Thread t, boolean playerDecides) {
        return !playerDecides || !t.getName().startsWith("Worker-");
    }

    private static void lower(boolean playerDecides) {
        for (Thread t : live()) {
            if (t == null || BEFORE.containsKey(t) || !background(t.getName()) || !ours(t, playerDecides)) continue;
            int had = t.getPriority();
            BEFORE.put(t, had);
            if (had > LOWERED) t.setPriority(LOWERED);
        }
    }

    private static void restore(boolean playerDecides) {
        if (BEFORE.isEmpty()) return;
        BEFORE.forEach((t, had) -> {
            if (had > LOWERED && t.isAlive() && t.getPriority() == LOWERED && ours(t, playerDecides)) t.setPriority(had);
        });
        BEFORE.clear();
    }

    /** All live threads, without stopping them as getAllStackTraces does. */
    private static Thread[] live() {
        ThreadGroup root = Thread.currentThread().getThreadGroup();
        while (root.getParent() != null) root = root.getParent();
        Thread[] found = new Thread[root.activeCount() + 32];
        while (root.enumerate(found, true) == found.length) found = new Thread[found.length * 2]; // full: may be cut off
        return found;
    }
}
