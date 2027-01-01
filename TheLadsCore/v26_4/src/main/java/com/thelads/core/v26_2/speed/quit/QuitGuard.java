package com.thelads.core.v26_2.speed.quit;

import com.thelads.core.client.FastQuit;
import com.thelads.core.perf.speed.SpeedFeature;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Method by vancevoj (Antimatter), rebuilt for Lads: ends a game whose close or shutdown hooks hang. The count starts when
 * Minecraft.close begins (the disconnect and its wait for the server are over by then) or when the JVM runs its shutdown
 * hooks, and starts again for as long as any world is being saved: a save is never cut short. A report is written first.
 */
public final class QuitGuard {
    /** Well past vanilla's own 15 s watchdog, which cannot end a JVM whose shutdown hooks hang. */
    private static final long LIMIT_NANOS = TimeUnit.SECONDS.toNanos(30);
    private static final long LOOK_MILLIS = 250;

    private static final Set<Thread> SERVERS = ConcurrentHashMap.newKeySet();
    private static volatile int exitCode;
    private static boolean hooked;
    private static boolean watching;

    private QuitGuard() {}

    /** The integrated server's thread, as it starts to run. */
    public static void serverThread(Thread thread) {
        SERVERS.removeIf(t -> !t.isAlive());
        SERVERS.add(thread);
    }

    /** The exit code of a crash that is about to end the game: a cut exit keeps it. */
    public static void crashing(int code) {
        exitCode = code;
    }

    /** Adds our shutdown hook, which only starts the watching thread and returns. */
    public static synchronized void install() {
        if (hooked) return;
        hooked = true;
        try {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> watch("a shutdown hook did not return"), "Lads quit guard hook"));
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.QUIT_GUARD, t);
        }
    }

    /** Starts the count, once. */
    public static synchronized void watch(String what) {
        if (watching || !SpeedFeature.QUIT_GUARD.on()) return;
        try {
            Thread guard = new Thread(() -> guard(what), "Lads quit guard");
            guard.setDaemon(true);
            guard.start();
            watching = true;
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.QUIT_GUARD, t);
        }
    }

    private static void guard(String what) {
        try {
            QuitClock clock = new QuitClock(LIMIT_NANOS, System.nanoTime());
            while (true) {
                Thread.sleep(LOOK_MILLIS);
                if (!clock.due(saving(), System.nanoTime())) continue;
                if (!SpeedFeature.QUIT_GUARD.on()) return;
                report(what);
                if (saving()) continue; // one began while the report was written
                Runtime.getRuntime().halt(exitCode);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.QUIT_GUARD, t); // the game then closes, or hangs, as vanilla does
        }
    }

    /**
     * A background save of FastQuit, a server thread we saw start, or any thread by vanilla's server name (in case the server
     * mixin was not applied).
     */
    private static boolean saving() {
        if (FastQuit.anySaving()) return true;
        for (Thread thread : SERVERS) if (thread.isAlive()) return true;
        for (Thread thread : Thread.getAllStackTraces().keySet()) {
            if (thread.isAlive() && "Server thread".equals(thread.getName())) return true;
        }
        return false;
    }

    private static void report(String what) {
        StringBuilder text = new StringBuilder();
        text.append("Lads Speed, Stuck Close Guard, ").append(LocalDateTime.now()).append('\n')
            .append("Closing hung (").append(what).append(") for ").append(TimeUnit.NANOSECONDS.toSeconds(LIMIT_NANOS))
            .append(" s with nothing left to save, so the game was ended with code ").append(exitCode).append(".\n")
            .append("Threads at that moment:\n");
        for (Map.Entry<Thread, StackTraceElement[]> entry : Thread.getAllStackTraces().entrySet()) {
            Thread thread = entry.getKey();
            text.append('\n').append(thread.getName()).append(" (").append(thread.getState())
                .append(thread.isDaemon() ? ", daemon)" : ")").append('\n');
            for (StackTraceElement frame : entry.getValue()) text.append("    at ").append(frame).append('\n');
        }
        try {
            Path file = FabricLoader.getInstance().getGameDir().resolve("logs").resolve("lads-speed-quit-stuck.txt");
            Files.createDirectories(file.getParent());
            Files.writeString(file, text, StandardCharsets.UTF_8);
            System.out.println("Lads speed: closing hung, ending the game; report in " + file);
        } catch (IOException | RuntimeException e) {
            System.out.println("Lads speed: closing hung, ending the game; the report could not be written: " + e);
            System.out.println(text);
        }
    }
}
