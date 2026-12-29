package com.thelads.core.v26_2.mcopt.pace;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Windows' high-resolution waitable timer (Windows 10 1803+). LockSupport.parkNanos rounds to whole milliseconds on Windows, which is
 * too coarse to end a frame wait with a spin of a quarter millisecond. One timer: render thread only.
 */
final class HighResTimer {
    private static final Logger LOGGER = LoggerFactory.getLogger("TheLadsCore");
    private static final int CREATE_WAITABLE_TIMER_HIGH_RESOLUTION = 2, TIMER_ALL_ACCESS = 0x1F0003;
    private static final MethodHandle SET, WAIT;
    private static final MemorySegment TIMER, DUE;
    private static boolean available;

    static {
        MethodHandle set = null, wait = null;
        MemorySegment timer = MemorySegment.NULL, due = MemorySegment.NULL;
        if (System.getProperty("os.name", "").startsWith("Windows")) {
            try {
                Linker linker = Linker.nativeLinker();
                SymbolLookup kernel32 = SymbolLookup.libraryLookup("kernel32.dll", Arena.global());
                MethodHandle create = linker.downcallHandle(kernel32.findOrThrow("CreateWaitableTimerExW"),
                    FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT));
                set = linker.downcallHandle(kernel32.findOrThrow("SetWaitableTimer"),
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.ADDRESS,
                        ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
                wait = linker.downcallHandle(kernel32.findOrThrow("WaitForSingleObject"),
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
                due = Arena.global().allocate(ValueLayout.JAVA_LONG);
                timer = (MemorySegment) create.invokeExact(MemorySegment.NULL, MemorySegment.NULL, CREATE_WAITABLE_TIMER_HIGH_RESOLUTION, TIMER_ALL_ACCESS);
            } catch (Throwable t) {
                LOGGER.warn("High-resolution timer unavailable: " + t);
            }
        }
        SET = set;
        WAIT = wait;
        TIMER = timer;
        DUE = due;
        available = timer.address() != 0L;
        LOGGER.info("Lads input: frame waits use {}", available ? "the high-resolution timer" : "thread parks");
    }

    private HighResTimer() {}

    static boolean available() {
        return available;
    }

    /** Sleeps about this long; false = no timer, nothing was waited. */
    static boolean sleep(long ns) {
        if (!available) return false;
        try {
            DUE.set(ValueLayout.JAVA_LONG, 0L, -(ns / 100L)); // negative = relative, in 100 ns units
            int set = (int) SET.invokeExact(TIMER, DUE, 0, MemorySegment.NULL, MemorySegment.NULL, 0);
            if (set != 0 && (int) WAIT.invokeExact(TIMER, (int) (ns / 1_000_000L) + 50) == 0) return true;
        } catch (Throwable t) {
            LOGGER.warn("High-resolution timer failed: " + t);
        }
        available = false;
        return false;
    }
}
