package com.thelads.core.v26_2.speed.mema;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import org.junit.jupiter.api.Test;

class StateGridTest {
    private static final Property<?>[] KEYS = {
        IntegerProperty.create("level", 2, 5), BooleanProperty.create("lit"), IntegerProperty.create("turn", 0, 2)
    };

    /** Every combination, each with its own values as text in place of a state. */
    private static Map<List<Comparable<?>>, Object> all() {
        List<List<Comparable<?>>> rows = new ArrayList<>();
        rows.add(List.of());
        for (Property<?> key : KEYS) {
            List<List<Comparable<?>>> longer = new ArrayList<>();
            for (List<Comparable<?>> row : rows) {
                for (Object value : key.getPossibleValues()) {
                    List<Comparable<?>> next = new ArrayList<>(row);
                    next.add((Comparable<?>) value);
                    longer.add(next);
                }
            }
            rows = longer;
        }
        Map<List<Comparable<?>>, Object> states = new LinkedHashMap<>();
        for (List<Comparable<?>> row : rows) states.put(List.copyOf(row), row.toString());
        return states;
    }

    @Test
    void everyNeighbourIsTheRightOne() {
        Map<List<Comparable<?>>, Object> states = all();
        StateGrid grid = StateGrid.of(KEYS, states);
        assertNotNull(grid);
        int index = 0; // all() counts the last property fastest, as the grid does
        for (List<Comparable<?>> row : states.keySet()) {
            for (int p = 0; p < KEYS.length; p++) {
                List<?> possible = KEYS[p].getPossibleValues();
                for (int v = 0; v < possible.size(); v++) {
                    List<Comparable<?>> changed = new ArrayList<>(row);
                    changed.set(p, (Comparable<?>) possible.get(v));
                    assertEquals(states.get(changed), grid.neighbour(index, p, v));
                }
            }
            index++;
        }
        assertThrows(ArrayIndexOutOfBoundsException.class, () -> grid.neighbour(0, 1, 2));
    }

    @Test
    void statesThatDoNotFitAreRefused() {
        Map<List<Comparable<?>>, Object> hole = all();
        hole.remove(hole.keySet().iterator().next());
        assertNull(StateGrid.of(KEYS, hole));
        hole.put(List.of(2, true), "too short");
        assertNull(StateGrid.of(KEYS, hole));
        Map<List<Comparable<?>>, Object> extra = all();
        extra.put(List.of(2), "one too many");
        assertNull(StateGrid.of(KEYS, extra));
    }
}
