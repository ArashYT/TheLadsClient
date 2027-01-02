package com.thelads.core.v26_2.speed.light;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.world.level.lighting.LightEngine;
import net.minecraft.world.level.lighting.SkyLightSectionStorage;

/**
 * The hidden parts of the game's light engine. Read by name instead of through accessor mixins: block and sky light share
 * them but are switched apart, and the tests run on the plain game classes. Each is read once per engine.
 */
final class LightParts {
    private static final MethodHandle CHECK_NODE = method(LightEngine.class, "checkNode", long.class);
    private static final MethodHandle DECREASES = method(LightEngine.class, "propagateDecreases");
    private static final MethodHandle INCREASES = method(LightEngine.class, "propagateIncreases");
    private static final MethodHandle TOP_SECTION = method(SkyLightSectionStorage.class, "getTopSectionY", long.class);
    private static final MethodHandle BOTTOM_SECTION = method(SkyLightSectionStorage.class, "getBottomSectionY");

    private LightParts() {}

    static Field field(Class<?> owner, String name) {
        try {
            Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    @SuppressWarnings("unchecked")
    static <T> T read(Class<?> owner, String name, Object from) {
        try {
            return (T) field(owner, name).get(from);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    private static MethodHandle method(Class<?> owner, String name, Class<?>... arguments) {
        try {
            Method method = owner.getDeclaredMethod(name, arguments);
            method.setAccessible(true);
            return MethodHandles.lookup().unreflect(method);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    static void checkNode(LightEngine<?, ?> engine, long node) {
        try {
            CHECK_NODE.invoke(engine, node);
        } catch (Throwable t) {
            throw LightParts.<RuntimeException>same(t);
        }
    }

    /** The game's own two passes over its queues. */
    static int propagate(LightEngine<?, ?> engine) {
        try {
            int count = (int) DECREASES.invoke(engine);
            return count + (int) INCREASES.invoke(engine);
        } catch (Throwable t) {
            throw LightParts.<RuntimeException>same(t);
        }
    }

    static int topSection(SkyLightSectionStorage storage, long zeroNode) {
        try {
            return (int) TOP_SECTION.invoke(storage, zeroNode);
        } catch (Throwable t) {
            throw LightParts.<RuntimeException>same(t);
        }
    }

    static int bottomSection(SkyLightSectionStorage storage) {
        try {
            return (int) BOTTOM_SECTION.invoke(storage);
        } catch (Throwable t) {
            throw LightParts.<RuntimeException>same(t);
        }
    }

    /** An error of the game leaves here unchanged. */
    @SuppressWarnings("unchecked")
    private static <T extends Throwable> T same(Throwable t) throws T {
        throw (T) t;
    }
}
