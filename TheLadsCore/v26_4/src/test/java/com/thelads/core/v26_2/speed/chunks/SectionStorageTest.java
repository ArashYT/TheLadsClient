package com.thelads.core.v26_2.speed.chunks;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.util.ZeroBitStorage;
import net.minecraft.world.level.chunk.HashMapPalette;
import net.minecraft.world.level.chunk.MissingPaletteEntryException;
import org.junit.jupiter.api.Test;

class SectionStorageTest {
    private static List<Object> values(int count) {
        List<Object> values = new ArrayList<>();
        for (int i = 0; i < count; i++) values.add(new Object());
        return values;
    }

    @Test
    void idsAreTheStoragesOwn() {
        assertNull(PaletteReads.layoutDifference());
    }

    @Test
    void vanillaKeepsTheRest() {
        SimpleBitStorage storage = new SimpleBitStorage(4, 4096);
        assertEquals(-1, PaletteReads.id(storage, -1));
        assertEquals(-1, PaletteReads.id(storage, 4096));
        assertEquals(-1, PaletteReads.id(new SimpleBitStorage(15, 4096), 0));
        assertEquals(-1, PaletteReads.id(new ZeroBitStorage(4096), 0));
    }

    /** New ids count up in order of first appearance, and every position keeps its value. */
    @Test
    void renumbersInOrderOfAppearance() {
        Random random = new Random(3);
        SectionPacker.Scratch scratch = new SectionPacker.Scratch();
        for (int size : new int[] {4096, 64}) {
            for (int bits = 1; bits <= 8; bits++) {
                List<Object> old = values(1 << bits);
                int[] ids = new int[size];
                int used = 1 + random.nextInt(1 << bits);
                for (int i = 0; i < size; i++) ids[i] = i > 0 && random.nextInt(3) > 0 ? ids[i - 1] : random.nextInt(used);
                HashMapPalette<Object> to = new HashMapPalette<>(bits);
                int[] ours = SectionPacker.renumber(scratch, new SimpleBitStorage(bits, size, ids), new HashMapPalette<>(bits, old), to);

                List<Object> order = new ArrayList<>();
                assertEquals(size, ours.length);
                for (int i = 0; i < size; i++) {
                    Object value = old.get(ids[i]);
                    if (!order.contains(value)) order.add(value);
                    assertEquals(order.indexOf(value), ours[i], bits + " bits at " + i);
                }
                assertEquals(order, to.getEntries());
            }
        }
    }

    @Test
    void coversOneValueAndRefusesOtherShapes() {
        SectionPacker.Scratch scratch = new SectionPacker.Scratch();
        HashMapPalette<Object> to = new HashMapPalette<>(0);
        int[] ours = SectionPacker.renumber(scratch, new ZeroBitStorage(4096), new HashMapPalette<>(0, values(1)), to);
        assertArrayEquals(new int[4096], ours);
        assertEquals(1, to.getSize());
        assertNull(SectionPacker.renumber(scratch, new SimpleBitStorage(9, 4096), new HashMapPalette<>(9), new HashMapPalette<>(9)));
        assertNull(SectionPacker.renumber(scratch, new SimpleBitStorage(4, 100), new HashMapPalette<>(4), new HashMapPalette<>(4)));
    }

    @Test
    void damagedSectionGoesToVanilla() {
        int[] ids = new int[64];
        ids[10] = 3;
        HashMapPalette<Object> from = new HashMapPalette<>(2, values(1)), to = new HashMapPalette<>(2);
        SimpleBitStorage storage = new SimpleBitStorage(2, 64, ids);
        int[] vanilla = new int[64];
        // Vanilla throws for it: that reaches the caller. (Nothing is switched off, or this would need the config.)
        assertThrows(MissingPaletteEntryException.class, () -> SectionPacker.contents(storage, from, to, args -> {
            from.valueFor(3);
            return vanilla;
        }));
    }
}
