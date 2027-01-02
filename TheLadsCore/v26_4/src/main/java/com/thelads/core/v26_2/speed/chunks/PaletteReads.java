package com.thelads.core.v26_2.speed.chunks;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.perf.speed.chunks.PackedWords;
import net.minecraft.util.BitStorage;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.world.level.chunk.HashMapPalette;
import net.minecraft.world.level.chunk.LinearPalette;
import net.minecraft.world.level.chunk.Palette;

/** The two halves of reading one block or biome of a section: its palette id, then the value behind that id. */
public final class PaletteReads {
    private static final boolean LAYOUT_KNOWN;

    static {
        boolean known = false;
        // Once, before the first read: the layout must be the one this game's own storage uses.
        try {
            String wrong = layoutDifference();
            known = wrong == null;
            if (!known) SpeedFeature.fail(SpeedFeature.CHUNKS_PALETTE_READS, new IllegalStateException(wrong));
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.CHUNKS_PALETTE_READS, t);
        }
        LAYOUT_KNOWN = known;
    }

    private PaletteReads() {}

    /** The id at {@code index}, or -1 when vanilla must read it (other storage, other width, index out of range). */
    public static int id(BitStorage storage, int index) {
        if (!LAYOUT_KNOWN || storage.getClass() != SimpleBitStorage.class || index < 0 || index >= storage.getSize()) return -1;
        return PackedWords.read(storage.getRaw(), storage.getBits(), index);
    }

    /** {@code palette.valueFor(id)}, each common palette from its own call so the compiler can inline it. Throws what it throws. */
    public static Object value(Palette<?> palette, int id) {
        if (palette.getClass() == LinearPalette.class) return ((LinearPalette<?>) palette).valueFor(id);
        if (palette.getClass() == HashMapPalette.class) return ((HashMapPalette<?>) palette).valueFor(id);
        return palette.valueFor(id);
    }

    /** What {@link PackedWords} reads differently from the storage itself, or null. */
    static String layoutDifference() {
        for (int bits = PackedWords.MIN_BITS; bits <= PackedWords.MAX_BITS; bits++) {
            int[] values = new int[4096];
            for (int i = 0; i < values.length; i++) values[i] = (i * 0x9E3779B1) >>> (32 - bits);
            SimpleBitStorage storage = new SimpleBitStorage(bits, values.length, values);
            for (int i = 0; i < values.length; i++) {
                int ours = PackedWords.read(storage.getRaw(), bits, i), vanilla = storage.get(i);
                if (ours != vanilla) return bits + " bits at " + i + ": " + ours + " instead of " + vanilla;
            }
        }
        return null;
    }
}
