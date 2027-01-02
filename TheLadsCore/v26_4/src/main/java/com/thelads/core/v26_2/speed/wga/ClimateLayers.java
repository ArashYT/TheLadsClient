package com.thelads.core.v26_2.speed.wga;

import com.thelads.core.perf.speed.wga.LayeredBoxes;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.level.biome.Climate;

/**
 * The game's biome search tree of one parameter list, as {@link LayeredBoxes}. The tree's classes are closed to us, so it is
 * read once by reflection. Never changes afterwards; shared by the worker threads.
 */
public final class ClimateLayers {
    /** Below this the game's own search is already short. */
    private static final int WORTH_IT = 64;

    private final Climate.ParameterList<?> list;
    /** Null: the game's search stays in use for this list. */
    final LayeredBoxes boxes;
    /** The game's leaves and what they hold, in walking order. */
    final Object[] leaves;
    final Object[] values;
    final Map<Object, Integer> numbers = new IdentityHashMap<>();
    /** The leaf each thread found last; the game lets it win when distances are equal. */
    final ThreadLocal<Object> last;

    private ClimateLayers(Climate.ParameterList<?> list, LayeredBoxes boxes, List<Object> leaves, List<Object> values, ThreadLocal<Object> last) {
        this.list = list;
        this.boxes = boxes;
        this.leaves = leaves.toArray();
        this.values = values.toArray();
        this.last = last;
        for (int i = 0; i < this.leaves.length; i++) numbers.put(this.leaves[i], i);
    }

    public boolean isOf(Climate.ParameterList<?> list) {
        return this.list == list;
    }

    @SuppressWarnings("unchecked")
    public static ClimateLayers read(Climate.ParameterList<?> list) throws ReflectiveOperationException {
        List<Object> leaves = new ArrayList<>();
        List<Object> values = new ArrayList<>();
        if (list.getClass() != Climate.ParameterList.class || list.values().size() < WORTH_IT) {
            return new ClimateLayers(list, null, leaves, values, null);
        }
        Object tree = field(Climate.ParameterList.class, "index").get(list);
        Object root = field(tree.getClass(), "root").get(tree);
        ThreadLocal<Object> last = (ThreadLocal<Object>) field(tree.getClass(), "lastResult").get(tree);
        String name = tree.getClass().getName();
        ClassLoader loader = tree.getClass().getClassLoader();
        Field space = field(Class.forName(name + "$Node", false, loader), "parameterSpace");
        Field children = field(Class.forName(name + "$SubTree", false, loader), "children");
        Field value = field(Class.forName(name + "$Leaf", false, loader), "value");

        LayeredBoxes.Builder builder = new LayeredBoxes.Builder();
        walk(root, builder, space, children, value, leaves, values);
        LayeredBoxes boxes = leaves.size() == list.values().size() ? builder.build() : null;
        return new ClimateLayers(list, boxes, leaves, values, last);
    }

    private static void walk(
        Object node, LayeredBoxes.Builder builder, Field space, Field children, Field value, List<Object> leaves, List<Object> values
    ) throws IllegalAccessException {
        Climate.Parameter[] ranges = (Climate.Parameter[]) space.get(node);
        if (ranges.length != LayeredBoxes.AXES) throw new IllegalStateException("biome tree with " + ranges.length + " directions");
        long[] box = new long[LayeredBoxes.AXES * 2];
        for (int i = 0; i < ranges.length; i++) {
            box[i * 2] = ranges[i].min();
            box[i * 2 + 1] = ranges[i].max();
        }
        if (value.getDeclaringClass().isInstance(node)) {
            builder.leaf(box);
            leaves.add(node);
            values.add(value.get(node));
            return;
        }
        int branch = builder.open(box);
        for (Object child : (Object[]) children.get(node)) walk(child, builder, space, children, value, leaves, values);
        builder.close(branch);
    }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
}
