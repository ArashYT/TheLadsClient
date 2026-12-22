package com.thelads.core.v1_21_11.feature;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.fabricmc.loader.api.FabricLoader;

/**
 * 1.21.11: QA reflection on private vanilla members. The game runs under intermediary names, so members are asked for by their
 * intermediary name and descriptor and mapped to whatever the running game calls them.
 */
final class MemberQa12111 {
    static Field field(Class<?> owner, String intermediary, String descriptor) throws ReflectiveOperationException {
        var mappings = FabricLoader.getInstance().getMappingResolver();
        Field field = owner.getDeclaredField(mappings.mapFieldName("intermediary", mappings.unmapClassName("intermediary", owner.getName()),
            intermediary, descriptor));
        field.setAccessible(true);
        return field;
    }

    static Method method(Class<?> owner, String intermediary, String descriptor, Class<?>... parameters) throws ReflectiveOperationException {
        var mappings = FabricLoader.getInstance().getMappingResolver();
        Method method = owner.getDeclaredMethod(mappings.mapMethodName("intermediary", mappings.unmapClassName("intermediary", owner.getName()),
            intermediary, descriptor), parameters);
        method.setAccessible(true);
        return method;
    }
}
