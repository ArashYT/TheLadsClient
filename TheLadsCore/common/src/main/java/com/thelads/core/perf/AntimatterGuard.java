package com.thelads.core.perf;

import com.thelads.core.client.HypixelSafetyManager;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.LoggerFactory;

/**
 * Antimatter (a third-party mod) has features that change what or when the client sends. While {@link HypixelSafetyManager} does not
 * allow {@link #GATE} they are held off, and put back afterwards if the player's saved value is on. Reflection only; client thread.
 */
public final class AntimatterGuard {
    /** Server-safety gate key in {@link HypixelSafetyManager} (also stored in server_bypasses.json). */
    public static final String GATE = "AntimatterNetwork";
    /** The option in Performance (only there with the mod), where the bypass warning is reached. */
    public static final String OPTION = "Antimatter network tweaks";
    /** Packet batching, early loading-screen close, key screens before the tick, chunk packet pacing, custom land channel, early connect, mouse resampling. */
    static final String[] FEATURES = {"CLIENT_PACKETS", "JOIN_EXIT", "JOIN_FIRST_VIEW", "INSTANT_KEYS", "CHUNK_PACE", "CHUNK_READY",
        "DISTANT_LAND", "BOOT_JOIN", "BOOT_INSTANT_NAV", "MOUSE_RESAMPLE"};
    /** Mirrored from {@link #OPTION}; off keeps the features held everywhere. */
    public static volatile boolean enabled = true;

    /** The features by index, so the decision logic runs without the mod. */
    interface Slots {
        boolean get(int i);
        void set(int i, boolean on);
        /** The player's saved value. */
        boolean saved(int i);
    }

    private static final boolean[] WANTED = new boolean[FEATURES.length];
    private static Antimatter mod;
    private static boolean dead, allowedNow, reported;

    private AntimatterGuard() {}

    public static boolean modPresent() {
        return BuiltInRender.modPresent("antimatter");
    }

    /** Every client tick; {@code inGame} false holds the features off (menus, connecting). */
    public static void tick(boolean modLoaded, boolean inGame) {
        if (!modLoaded || dead) return;
        try {
            if (mod == null) mod = new Antimatter();
            boolean allowed = enabled && inGame && HypixelSafetyManager.isAllowed(GATE);
            apply(allowed, mod, WANTED);
            if (!reported || allowed != allowedNow) {
                reported = true;
                allowedNow = allowed;
                LoggerFactory.getLogger("TheLadsCore").info("Lads {}", status());
            }
        } catch (Throwable e) {
            dead = true;
            LoggerFactory.getLogger("TheLadsCore").warn("[Lads] Antimatter guard stopped: {}", e.toString());
        }
    }

    static void apply(boolean allowed, Slots slots, boolean[] wanted) {
        for (int i = 0; i < wanted.length; i++) {
            if (!allowed) {
                if (slots.get(i)) {
                    wanted[i] = true;
                    slots.set(i, false);
                }
            } else if (wanted[i]) {
                if (slots.saved(i)) slots.set(i, true);
                wanted[i] = false;
            }
        }
    }

    /** True while at least one feature is being held off. */
    public static boolean forcedOff() {
        for (boolean held : WANTED) if (held) return true;
        return false;
    }

    /** One line for the log and QA. */
    public static String status() {
        List<String> held = new ArrayList<>();
        for (int i = 0; i < FEATURES.length; i++) if (WANTED[i]) held.add(FEATURES[i]);
        return "antimatter guard: allowed=" + allowedNow + " held=" + held;
    }

    /** The mod's enum constants and config, looked up once. A constant this version lacks is skipped. */
    private static final class Antimatter implements Slots {
        private final Object[] features = new Object[FEATURES.length];
        private final Field on;
        private Method fileValue;

        Antimatter() throws ReflectiveOperationException {
            ClassLoader loader = AntimatterGuard.class.getClassLoader();
            Class<?> type = Class.forName("ee.vance.antimatter.core.Feature", true, loader);
            on = type.getDeclaredField("on");
            on.setAccessible(true);
            for (Object constant : type.getEnumConstants()) {
                for (int i = 0; i < FEATURES.length; i++) if (FEATURES[i].equals(((Enum<?>) constant).name())) features[i] = constant;
            }
            try {
                fileValue = Class.forName("ee.vance.antimatter.core.Config", true, loader).getDeclaredMethod("fileValue", type);
                fileValue.setAccessible(true);
            } catch (Throwable e) {
                noSavedValue(e);
            }
        }

        private void noSavedValue(Throwable e) {
            fileValue = null;
            LoggerFactory.getLogger("TheLadsCore").warn("[Lads] Antimatter guard: saved values unreadable, restoring as they were: {}", e.toString());
        }

        @Override
        public boolean get(int i) {
            if (features[i] == null) return false;
            try {
                return on.getBoolean(features[i]);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }

        @Override
        public void set(int i, boolean value) {
            if (features[i] == null) return;
            try {
                on.setBoolean(features[i], value);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }

        @Override
        public boolean saved(int i) {
            if (fileValue == null) return true;
            try {
                return (Boolean) fileValue.invoke(null, features[i]);
            } catch (Throwable e) {
                noSavedValue(e);
                return true;
            }
        }
    }
}
