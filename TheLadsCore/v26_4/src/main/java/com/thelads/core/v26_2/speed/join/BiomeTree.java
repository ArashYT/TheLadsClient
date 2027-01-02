package com.thelads.core.v26_2.speed.join;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.minecraft.world.level.biome.Climate;

/** Turns a {@link BoxTree} plan into the game's own tree objects; the lowest level is left to the game's own build. */
public final class BiomeTree {
    private static final String TREE = "net.minecraft.world.level.biome.Climate$RTree";
    private static final MethodHandle SUB_TREE, GAME_BUILD;

    static {
        try { // closed classes of the game; if they look different the mixin's caller falls back
            ClassLoader loader = BiomeTree.class.getClassLoader();
            Class<?> tree = Class.forName(TREE, false, loader), node = Class.forName(TREE + "$Node", false, loader),
                    subTree = Class.forName(TREE + "$SubTree", false, loader);
            SUB_TREE = MethodHandles.privateLookupIn(subTree, MethodHandles.lookup())
                    .findConstructor(subTree, MethodType.methodType(void.class, List.class, List.class))
                    .asType(MethodType.methodType(Object.class, List.class, List.class));
            GAME_BUILD = MethodHandles.privateLookupIn(tree, MethodHandles.lookup())
                    .findStatic(tree, "build", MethodType.methodType(node, int.class, List.class, int.class))
                    .asType(MethodType.methodType(Object.class, int.class, List.class, int.class));
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private BiomeTree() {}

    /** Whether the game's build may be replaced for these arguments; its small cases are its own. */
    public static boolean fits(int axes, int nodes, int fanout) {
        return axes == BoxTree.AXES && fanout == BoxTree.FANOUT && nodes > BoxTree.FANOUT;
    }

    /** What the game's build makes of {@code nodes}, whose boxes {@code box} reads. Leaves the list as it is. */
    public static Object build(List<?> nodes, Function<Object, Climate.Parameter[]> box) throws Throwable {
        Object[] all = nodes.toArray();
        long[] lo = new long[all.length * BoxTree.AXES], hi = new long[lo.length];
        for (int i = 0, at = 0; i < all.length; i++) {
            Climate.Parameter[] spans = box.apply(all[i]);
            for (int axis = 0; axis < BoxTree.AXES; axis++, at++) {
                lo[at] = spans[axis].min();
                hi[at] = spans[axis].max();
            }
        }
        return node(BoxTree.plan(lo, hi, all.length), all);
    }

    private static Object node(BoxTree.Part part, Object[] all) throws Throwable {
        if (part.parts() == null) {
            List<Object> few = new ArrayList<>(part.members().length); // the game sorts it in place
            for (int member : part.members()) few.add(all[member]);
            return (Object) GAME_BUILD.invokeExact(BoxTree.AXES, (List) few, BoxTree.FANOUT);
        }
        List<Object> children = new ArrayList<>(part.parts().length);
        for (BoxTree.Part child : part.parts()) children.add(node(child, all));
        List<Climate.Parameter> box = new ArrayList<>(BoxTree.AXES);
        for (int axis = 0; axis < BoxTree.AXES; axis++) box.add(new Climate.Parameter(part.lo()[axis], part.hi()[axis]));
        return (Object) SUB_TREE.invokeExact((List) box, (List) children);
    }
}
