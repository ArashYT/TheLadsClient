package com.thelads.core.v26_2.speed.tick;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.MethodNode;

class OtherHooksTest {
    private static final Set<String> NAMES = Set.of("tick", "animateTick");

    private static MethodNode method(String name, String annotation, String... selectors) {
        MethodNode method = new MethodNode(Opcodes.ACC_PRIVATE, name, "()V", null, null);
        AnnotationNode a = new AnnotationNode("Lorg/spongepowered/asm/mixin/" + annotation + ";");
        if (selectors.length > 0) a.visit("method", List.of(selectors));
        method.visibleAnnotations = List.of(a);
        return method;
    }

    @Test
    void findsInjectorsAndOverwrites() {
        assertTrue(OtherHooks.touches(method("x", "injection/Inject", "other", "tick"), NAMES));
        assertTrue(OtherHooks.touches(method("x", "injection/Inject", "animateTick(III)V"), NAMES));
        assertTrue(OtherHooks.touches(method("x", "injection/Inject", "La/B;tick()V"), NAMES));
        assertTrue(OtherHooks.touches(method("x", "injection/Inject", "animate*"), NAMES));
        assertTrue(OtherHooks.touches(method("x", "injection/Inject", "/tick/"), NAMES));
        assertTrue(OtherHooks.touches(method("tick", "Overwrite"), NAMES));
    }

    @Test
    void leavesTheRestAlone() {
        assertFalse(OtherHooks.touches(method("x", "injection/Inject", "tickLid", "getTick()I"), NAMES));
        assertFalse(OtherHooks.touches(method("x", "injection/Inject", "<init>*"), NAMES));
        assertFalse(OtherHooks.touches(method("tick", "Shadow"), NAMES));
        assertFalse(OtherHooks.touches(method("tick", "gen/Invoker"), NAMES));
    }
}
