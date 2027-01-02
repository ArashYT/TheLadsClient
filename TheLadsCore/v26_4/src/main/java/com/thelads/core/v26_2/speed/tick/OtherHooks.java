package com.thelads.core.v26_2.speed.tick;

import java.util.List;
import java.util.Set;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.mixin.transformer.ClassInfo;

/**
 * Finds another mod's code inside a method we are about to skip: skipping would silence that mod too. When in doubt the
 * answer is "hooked", and vanilla runs.
 */
final class OtherHooks {
    private static final String MIXIN = "Lorg/spongepowered/asm/mixin/";

    private OtherHooks() {}

    /** The mixin that touches one of {@code methods} of {@code target}, or null. Ask only once the class is loaded. */
    static String in(Class<?> target, Set<String> methods) {
        try {
            ClassInfo info = ClassInfo.forName(target.getName());
            if (info == null) return target.getName() + " (unreadable)";
            for (IMixinInfo mixin : info.getAppliedMixins()) {
                if (mixin.getClassName().startsWith("com.thelads.")) continue;
                ClassNode node = mixin.getClassNode(ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                for (MethodNode method : node.methods) if (touches(method, methods)) return mixin.getClassName();
            }
            return null;
        } catch (Throwable t) {
            return t.toString();
        }
    }

    static boolean touches(MethodNode method, Set<String> names) {
        boolean helper = (method.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_SYNTHETIC)) != 0;
        for (List<AnnotationNode> list : lists(method)) for (AnnotationNode a : list) {
            if (a.desc.equals(MIXIN + "Shadow;") || a.desc.startsWith(MIXIN + "gen/")) helper = true;
            else if (selects(a, names)) return true;
        }
        return !helper && names.contains(method.name); // an overwrite
    }

    private static List<List<AnnotationNode>> lists(MethodNode method) {
        return List.of(method.visibleAnnotations == null ? List.of() : method.visibleAnnotations,
                method.invisibleAnnotations == null ? List.of() : method.invisibleAnnotations);
    }

    /** Whether an injector's {@code method} (texts) or {@code target} (@Desc) picks one of the names. */
    private static boolean selects(AnnotationNode a, Set<String> names) {
        if (a.values == null) return false;
        for (int i = 0; i + 1 < a.values.size(); i += 2) {
            Object key = a.values.get(i), value = a.values.get(i + 1);
            boolean method = key.equals("method"), target = key.equals("target");
            if (!method && !target) continue;
            for (Object one : value instanceof List<?> many ? many : List.of(value)) {
                if (one instanceof AnnotationNode) return true; // @Desc: rare, not worth reading
                if (method && picks(String.valueOf(one), names)) return true;
            }
        }
        return false;
    }

    /** Selectors look like {@code name}, {@code name(desc)ret}, {@code Lowner;name(desc)ret}, {@code name*} or a pattern. */
    private static boolean picks(String selector, Set<String> names) {
        if (selector.startsWith("@") || selector.startsWith("/") || selector.contains("name=") || selector.contains("desc=")) return true;
        int end = selector.indexOf('(');
        String name = end < 0 ? selector : selector.substring(0, end);
        name = name.substring(name.lastIndexOf(';') + 1);
        int star = name.indexOf('*');
        if (star < 0) return names.contains(name);
        String start = name.substring(0, star);
        return names.stream().anyMatch(n -> n.startsWith(start));
    }
}
