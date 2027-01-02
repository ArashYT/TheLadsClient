package com.thelads.core.v26_2.speed.chunks;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thelads.core.perf.speed.SpeedFeature;
import java.util.Arrays;
import java.util.List;
import net.minecraft.util.BitStorage;
import net.minecraft.world.level.chunk.HashMapPalette;
import net.minecraft.world.level.chunk.Palette;
import net.minecraft.world.level.chunk.PaletteResize;

/**
 * Renumbers a section's ids for saving. Vanilla looks the value up again each time the id changes along the section; here
 * each id is looked up once, at its first appearance. New numbers are handed out in the same order, so the saved palette
 * and data are the same. The result array belongs to the thread and is only valid until its next pack.
 */
public final class SectionPacker {
    private static final int MAX_BITS = 8, CHECK_EVERY = 256;
    private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);

    static final class Scratch {
        /** One array per section size (blocks, biomes), since callers may go by the array's length. */
        final int[] blocks = new int[4096], biomes = new int[64];
        /** Old id to new id, -1 while not seen. */
        final int[] renumbered = new int[1 << MAX_BITS];
        int packs;
    }

    private SectionPacker() {}

    /** Stands in for {@code PalettedContainer.reencodeContents}, which is {@code vanilla}. */
    @SuppressWarnings("unchecked")
    public static int[] contents(BitStorage storage, Palette<?> from, Palette<?> to, Operation<int[]> vanilla) {
        Scratch scratch = SCRATCH.get();
        if ((++scratch.packs & CHECK_EVERY - 1) == 0) return checked(scratch, storage, (Palette<Object>) from, (Palette<Object>) to, vanilla);
        Throwable problem;
        try {
            int[] ours = renumber(scratch, storage, (Palette<Object>) from, (Palette<Object>) to);
            if (ours != null) return ours;
            problem = null;
        } catch (Throwable t) {
            problem = t;
        }
        // What we put into the new palette so far is the start of vanilla's own order, so vanilla can go on with it.
        int[] contents = vanilla.call(storage, from, to);
        // A damaged section makes vanilla throw as well and never gets here.
        if (problem != null) SpeedFeature.fail(SpeedFeature.CHUNKS_PACK_FAST, problem);
        return contents;
    }

    /** Saves vanilla's result and compares ours with it. */
    private static int[] checked(Scratch scratch, BitStorage storage, Palette<Object> from, Palette<Object> to, Operation<int[]> vanilla) {
        int[] expected = vanilla.call(storage, from, to);
        try {
            if (to instanceof HashMapPalette<Object> expectedPalette && storage.getBits() <= MAX_BITS) {
                HashMapPalette<Object> palette = new HashMapPalette<>(storage.getBits());
                int[] ours = renumber(scratch, storage, from, palette);
                if (ours != null && !(Arrays.equals(expected, ours) && sameEntries(expectedPalette.getEntries(), palette.getEntries()))) {
                    throw new IllegalStateException("a packed section differs from vanilla's");
                }
            }
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.CHUNKS_PACK_FAST, t);
        }
        return expected;
    }

    /** The new ids, or null for a section this does not cover. */
    static <T> int[] renumber(Scratch scratch, BitStorage storage, Palette<T> from, Palette<T> to) {
        int bits = storage.getBits(), size = storage.getSize();
        if (bits > MAX_BITS) return null;
        int[] contents = size == scratch.blocks.length ? scratch.blocks : size == scratch.biomes.length ? scratch.biomes : null;
        if (contents == null) return null;
        int[] renumbered = scratch.renumbered;
        Arrays.fill(renumbered, 0, 1 << bits, -1);
        storage.unpack(contents);
        PaletteResize<T> noResize = PaletteResize.noResizeExpected();
        for (int i = 0; i < size; i++) {
            int old = contents[i], id = renumbered[old];
            if (id < 0) renumbered[old] = id = to.idFor(from.valueFor(old), noResize);
            contents[i] = id;
        }
        return contents;
    }

    private static boolean sameEntries(List<?> a, List<?> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) if (a.get(i) != b.get(i)) return false;
        return true;
    }
}
