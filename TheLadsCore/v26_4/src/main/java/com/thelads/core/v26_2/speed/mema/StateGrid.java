package com.thelads.core.v26_2.speed.mema;

import com.thelads.core.perf.speed.SpeedFeature;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.world.level.block.state.StateHolder;
import net.minecraft.world.level.block.state.properties.Property;
import org.spongepowered.asm.mixin.transformer.meta.MixinMerged;

/**
 * mem.states. Method by vancevoj (Antimatter), rebuilt for Lads. The states of one block are every combination of its
 * property values, so they fit one list in which changing a property moves a fixed number of places. That list replaces the
 * neighbour table vanilla gives to each state. A block whose states do not fit it exactly keeps vanilla's tables.
 */
public final class StateGrid {
    /** So many blocks have every answer of every state compared with vanilla's, all others those of one state. */
    private static final int FULL_PROOFS = 8;
    private static final AtomicInteger PROVED = new AtomicInteger();
    private static volatile Boolean readElsewhere;

    private final Object[] states;
    private final int[] sizes, strides;

    private StateGrid(Object[] states, int[] sizes, int[] strides) {
        this.states = states;
        this.sizes = sizes;
        this.strides = strides;
    }

    /** Gives all states of one block their place in a grid. On false none has one, and vanilla has to fill its tables. */
    @SuppressWarnings("unchecked")
    public static boolean place(Map<String, Property<?>> properties, Map<?, ?> byValues) {
        if (!SpeedFeature.MEM_STATES.on()) return false;
        StateGrid grid = null;
        try {
            if (readElsewhere()) throw new IllegalStateException("another mod changes StateHolder");
            Property<?>[] keys = properties.values().toArray(new Property<?>[0]);
            Map<List<Comparable<?>>, ?> states = (Map<List<Comparable<?>>, ?>) byValues;
            grid = of(keys, states);
            if (grid == null) return false;
            for (int i = 0; i < grid.states.length; i++) ((GridState) grid.states[i]).lads$speed$mema$grid(grid, i);
            grid.prove(keys, states);
            return true;
        } catch (Throwable t) {
            if (grid != null) grid.remove();
            SpeedFeature.fail(SpeedFeature.MEM_STATES, t);
            return false;
        }
    }

    /** The grid, or null unless each state sits exactly where its values say and no place is empty or taken twice. */
    static StateGrid of(Property<?>[] keys, Map<List<Comparable<?>>, ?> byValues) {
        int[] sizes = new int[keys.length], strides = new int[keys.length];
        long total = 1;
        for (int p = keys.length - 1; p >= 0; p--) {
            List<?> possible = keys[p].getPossibleValues();
            for (int v = 0; v < possible.size(); v++) if (place(keys[p], possible.get(v)) != v) return null;
            sizes[p] = possible.size();
            strides[p] = (int) total;
            total *= sizes[p];
            if (total == 0 || total > byValues.size()) return null;
        }
        if (total != byValues.size()) return null;
        Object[] states = new Object[(int) total];
        for (Map.Entry<List<Comparable<?>>, ?> entry : byValues.entrySet()) {
            List<Comparable<?>> values = entry.getKey();
            if (values.size() != keys.length || entry.getValue() == null) return null;
            int index = 0;
            for (int p = 0; p < keys.length; p++) {
                int v = place(keys[p], values.get(p));
                if (v < 0 || v >= sizes[p] || !keys[p].getPossibleValues().get(v).equals(values.get(p))) return null;
                index += v * strides[p];
            }
            if (states[index] != null) return null;
            states[index] = entry.getValue();
        }
        return new StateGrid(states, sizes, strides);
    }

    /** The state that differs from state {@code index} only in having value {@code value} for property {@code property}. */
    public Object neighbour(int index, int property, int value) {
        int size = sizes[property], stride = strides[property];
        if (value >= size) throw new ArrayIndexOutOfBoundsException(value); // as vanilla's table would
        return states[index + (value - index / stride % size) * stride];
    }

    /** Asks the states themselves, so a hook that was not applied shows up here too. */
    private void prove(Property<?>[] keys, Map<List<Comparable<?>>, ?> byValues) {
        int checked = PROVED.getAndIncrement() < FULL_PROOFS ? states.length : 1;
        for (int i = 0; i < checked; i++) {
            StateHolder<?, ?> state = (StateHolder<?, ?>) states[i];
            List<Comparable<?>> values = new ArrayList<>(keys.length);
            for (Property<?> key : keys) values.add(state.getValue(key));
            if (byValues.get(values) != state) throw new IllegalStateException("wrong place for " + state);
            for (int p = 0; p < keys.length; p++) {
                Comparable<?> own = values.get(p);
                for (Object other : keys[p].getPossibleValues()) {
                    values.set(p, (Comparable<?>) other);
                    if (changed(state, keys[p], other) != byValues.get(values)) {
                        throw new IllegalStateException("wrong neighbour of " + state + " for " + keys[p].getName() + "=" + other);
                    }
                }
                values.set(p, own);
            }
        }
    }

    private void remove() {
        for (Object state : states) if (state instanceof GridState placed) placed.lads$speed$mema$grid(null, 0);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static int place(Property<?> key, Object value) {
        return ((Property) key).getInternalIndex((Comparable) value);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object changed(StateHolder<?, ?> state, Property<?> key, Object value) {
        return ((StateHolder) state).setValue((Property) key, (Comparable) value);
    }

    /** Code another mod put into StateHolder may read the tables, which then have to exist. */
    private static boolean readElsewhere() {
        Boolean known = readElsewhere;
        if (known == null) {
            known = false;
            for (Method method : StateHolder.class.getDeclaredMethods()) {
                MixinMerged from = method.getAnnotation(MixinMerged.class);
                boolean foreign = from != null && !from.mixin().startsWith("com.thelads.");
                if (foreign || method.getReturnType() == Object[][].class) known = true;
            }
            readElsewhere = known;
        }
        return known;
    }

    /** What a state becomes through StateNeighbourMixin. */
    public interface GridState {
        void lads$speed$mema$grid(StateGrid grid, int index);
    }
}
