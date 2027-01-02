package com.thelads.core.v26_2.speed.pacing;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Flashback sets the game's clock itself while it plays or exports a replay, and reads it while it records. No dependency: its
 * public members are looked up once. If they are not as expected, the clock counts as in use and stays the game's own.
 */
final class ReplayClock {
    private static final boolean PRESENT = FabricLoader.getInstance().isModLoaded("flashback");
    private static final MethodHandle RECORDER, IN_REPLAY, EXPORTING;

    static {
        MethodHandle recorder = null, inReplay = null, exporting = null;
        if (PRESENT) {
            try {
                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                Class<?> flashback = Class.forName("com.moulberry.flashback.Flashback", false, ReplayClock.class.getClassLoader());
                recorder = lookup.unreflectGetter(flashback.getField("RECORDER")).asType(MethodType.methodType(Object.class));
                inReplay = lookup.findStatic(flashback, "isInReplay", MethodType.methodType(boolean.class));
                exporting = lookup.findStatic(flashback, "isExporting", MethodType.methodType(boolean.class));
            } catch (Throwable t) {
                recorder = null;
                System.out.println("Lads speed: pacing.exactClock stays off, Flashback cannot be asked: " + t);
            }
        }
        RECORDER = recorder;
        IN_REPLAY = inReplay;
        EXPORTING = exporting;
    }

    private ReplayClock() {}

    static boolean inUse() {
        if (!PRESENT) return false;
        if (RECORDER == null || IN_REPLAY == null || EXPORTING == null) return true;
        try {
            return (Object) RECORDER.invokeExact() != null || (boolean) IN_REPLAY.invokeExact() || (boolean) EXPORTING.invokeExact();
        } catch (Throwable t) {
            return true;
        }
    }
}
