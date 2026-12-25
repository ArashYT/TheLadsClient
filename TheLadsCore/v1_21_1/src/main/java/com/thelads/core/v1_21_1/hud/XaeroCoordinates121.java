package com.thelads.core.v1_21_1.hud;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.slf4j.LoggerFactory;

/**
 * Turns off Xaero's coordinates line under the minimap, which the modpack replaces with the Lads Coordinates element. Checked every
 * tick, so it is off after every start and Xaero's own settings cannot bring it back.
 */
final class XaeroCoordinates121 {
    private static boolean failed;

    private XaeroCoordinates121() { }

    static void off(Object mod) {
        if (failed) return;
        try {
            Object display = Class.forName("xaero.hud.minimap.info.BuiltInInfoDisplays").getField("COORDINATES").get(null);
            if (!Boolean.TRUE.equals(call(display, "getState"))) return;
            Object manager = call(call(call(mod, "getMinimap"), "getInfoDisplays"), "getManager");
            Object data = call(manager, "getLocalConfig");
            String id = (String) call(display, "getId");
            Class<?> entryType = Class.forName("xaero.hud.minimap.common.config.info.config.InfoDisplayConfigData");
            Map<String, Object> entries = new HashMap<>();
            for (Object other : ((Stream<?>) call(manager, "getStream")).toList()) {
                String key = (String) call(other, "getId");
                Object entry = data.getClass().getMethod("get", String.class).invoke(data, key);
                if (entry != null) entries.put(key, entry);
            }
            Object old = entries.get(id);
            Constructor<?> entry = entryType.getConstructor(Integer.class, Integer.class, String.class);
            if (old == null) {
                Class<?> displayType = display.getClass();
                old = Class.forName("xaero.hud.minimap.info.config.InfoDisplayConfigClientUtils")
                    .getMethod("createDefaultConfig", displayType, Class.forName("xaero.common.settings.ModSettings"), boolean.class)
                    .invoke(null, display, call(mod, "getSettings"), false);
            }
            entries.put(id, entry.newInstance(call(old, "getBackgroundColor"), call(old, "getTextColor"), "false"));
            Object updated = data.getClass().getConstructor(List.class, Map.class).newInstance(call(data, "copyOrder"), entries);
            Field setter = manager.getClass().getDeclaredField("localConfigSetter");
            setter.setAccessible(true);
            @SuppressWarnings("unchecked") Consumer<Object> save = (Consumer<Object>) setter.get(manager);
            save.accept(updated);
            call(manager, "clearStateCache");
            boolean off = !Boolean.TRUE.equals(call(display, "getState"));
            LoggerFactory.getLogger("TheLadsCore").info("[Lads] Xaero coordinates line off: {}", off);
            failed = !off; // a server-enforced setting wins: don't rewrite it every tick
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            failed = true;
            LoggerFactory.getLogger("TheLadsCore").warn("Cannot turn off Xaero's coordinates line", failure);
        }
    }

    private static Object call(Object object, String method) throws ReflectiveOperationException {
        return object.getClass().getMethod(method).invoke(object);
    }
}
