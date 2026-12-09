package com.thelads.core.client.qa;

import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.management.ObjectName;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** QA soak: a live-object class histogram from inside the game (the game runs with DisableAttachMechanism, so jcmd cannot attach). */
public final class QaHeap {
    private static final Logger LOGGER = LoggerFactory.getLogger("TheLadsCore");

    private QaHeap() {}

    /** GC.class_histogram (it runs a full GC first, so only live objects count) into dir/heap-tag.txt; logs the total and the top rows. */
    public static void histogram(String tag, Path dir) {
        try {
            String text = (String) ManagementFactory.getPlatformMBeanServer().invoke(new ObjectName("com.sun.management:type=DiagnosticCommand"),
                "gcClassHistogram", new Object[] {new String[0]}, new String[] {String[].class.getName()});
            Files.createDirectories(dir);
            Files.write(dir.resolve("heap-" + tag + ".txt"), text.getBytes(StandardCharsets.UTF_8));
            String[] lines = text.split("\\R");
            String total = lines.length > 0 ? lines[lines.length - 1].trim().replaceAll("\\s+", " ") : "?";
            StringBuilder top = new StringBuilder();
            for (int i = 2; i < Math.min(lines.length - 1, 12); i++) top.append("\n  ").append(lines[i].trim().replaceAll("\\s+", " "));
            LOGGER.info("Lads qa heap {}: {} (used {} MB){}", tag, total,
                (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) >> 20, top);
            // Thread dump next to it, so a growing java.lang.Thread count can be named.
            String threads = (String) ManagementFactory.getPlatformMBeanServer().invoke(new ObjectName("com.sun.management:type=DiagnosticCommand"),
                "threadPrint", new Object[] {new String[0]}, new String[] {String[].class.getName()});
            Files.write(dir.resolve("threads-" + tag + ".txt"), threads.getBytes(StandardCharsets.UTF_8));
            LOGGER.info("Lads qa heap {}: {} threads", tag, Thread.activeCount());
        } catch (Throwable e) {
            LOGGER.error("Lads qa heap {} FAILED", tag, e);
        }
    }

    /** Full heap dump of live objects into dir/heap-tag.hprof, for paths to GC roots when a histogram shows a class that keeps growing. */
    public static void heapDump(String tag, Path dir) {
        try {
            Files.createDirectories(dir);
            Path file = dir.resolve("heap-" + tag + ".hprof");
            Files.deleteIfExists(file);
            ManagementFactory.getPlatformMXBean(com.sun.management.HotSpotDiagnosticMXBean.class).dumpHeap(file.toAbsolutePath().toString(), true);
            LOGGER.info("Lads qa heapdump {}: {} ({} MB)", tag, file, Files.size(file) >> 20);
        } catch (Throwable e) {
            LOGGER.error("Lads qa heapdump {} FAILED", tag, e);
        }
    }

    private static long jfrId = -1;

    /** "start" begins a JFR recording with the profile settings (CPU samples, allocations, old objects); "stop" writes dir/tag.jfr. */
    public static void jfr(String action, String tag, Path dir) {
        try {
            var server = ManagementFactory.getPlatformMBeanServer();
            var jfr = new ObjectName("jdk.management.jfr:type=FlightRecorder");
            if (action.equals("start") && jfrId < 0) {
                jfrId = (Long) server.invoke(jfr, "newRecording", new Object[0], new String[0]);
                server.invoke(jfr, "setPredefinedConfiguration", new Object[] {jfrId, "profile"}, new String[] {long.class.getName(), String.class.getName()});
                server.invoke(jfr, "startRecording", new Object[] {jfrId}, new String[] {long.class.getName()});
                LOGGER.info("Lads qa jfr start {}", tag);
            } else if (action.equals("stop") && jfrId >= 0) {
                Files.createDirectories(dir);
                Path file = dir.resolve(tag + ".jfr").toAbsolutePath();
                server.invoke(jfr, "stopRecording", new Object[] {jfrId}, new String[] {long.class.getName()});
                server.invoke(jfr, "copyTo", new Object[] {jfrId, file.toString()}, new String[] {long.class.getName(), String.class.getName()});
                server.invoke(jfr, "closeRecording", new Object[] {jfrId}, new String[] {long.class.getName()});
                jfrId = -1;
                LOGGER.info("Lads qa jfr stop {}: {}", tag, file);
            }
        } catch (Throwable e) {
            LOGGER.error("Lads qa jfr {} {} FAILED", action, tag, e);
        }
    }

    private static long fpsSum, fpsSamples = -1, fpsStart;

    /** Average FPS between "fps start" and "fps stop": the game's per-second FPS reading, sampled every client tick through {@link #sample}. */
    public static void fps(String action, String tag) {
        if (action.equals("start")) { fpsSum = 0; fpsSamples = 0; fpsStart = System.nanoTime(); return; }
        if (fpsSamples <= 0) return;
        LOGGER.info("Lads qa fps {}: {} samples in {} s = {} fps", tag, fpsSamples, String.format(java.util.Locale.ROOT, "%.1f", (System.nanoTime() - fpsStart) / 1e9),
            String.format(java.util.Locale.ROOT, "%.1f", (double) fpsSum / fpsSamples));
        fpsSamples = -1;
    }

    /** Called once per client tick by the probes; no-op unless "fps start" ran. */
    public static void sample(int fps) {
        if (fpsSamples >= 0) { fpsSum += fps; fpsSamples++; }
    }
}
