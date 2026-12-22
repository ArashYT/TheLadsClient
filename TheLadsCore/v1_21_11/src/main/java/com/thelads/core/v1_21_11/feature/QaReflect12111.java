package com.thelads.core.v1_21_11.feature;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.MappingResolver;

/**
 * QA only: private game members by their intermediary names. 1.21.11 runs remapped (unlike 26.x), so a lookup by the source
 * name finds nothing in a packaged client; the loader's resolver maps the intermediary name to whatever this run uses.
 */
public final class QaReflect12111 {
    private QaReflect12111() {}

    public static Field field(Class<?> owner, String intermediary, Class<?> type) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(mappings().mapFieldName("intermediary", name(owner), intermediary, descriptor(type)));
        field.setAccessible(true);
        return field;
    }

    public static Method method(Class<?> owner, String intermediary, Class<?> returns, Class<?>... parameters) throws NoSuchMethodException {
        StringBuilder descriptor = new StringBuilder("(");
        for (Class<?> parameter : parameters) descriptor.append(descriptor(parameter));
        descriptor.append(')').append(descriptor(returns));
        Method method = owner.getDeclaredMethod(mappings().mapMethodName("intermediary", name(owner), intermediary, descriptor.toString()), parameters);
        method.setAccessible(true);
        return method;
    }

    private static MappingResolver mappings() { return FabricLoader.getInstance().getMappingResolver(); }

    private static String name(Class<?> type) { return mappings().unmapClassName("intermediary", type.getName()); }

    private static String descriptor(Class<?> type) {
        if (type.isArray()) return "[" + descriptor(type.getComponentType());
        if (type.isPrimitive()) return type.descriptorString();
        return "L" + name(type).replace('.', '/') + ";";
    }
}
