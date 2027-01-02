package com.thelads.core.v26_2.speed.memb;

import com.mojang.blaze3d.font.UnbakedGlyph;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.memb.mixin.UnihexGlyphAccessor;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.gui.font.providers.UnihexProvider;

/** The letters of one unihex font as {@link GlyphPage}s; the game's letter object is made when a text asks for it. */
public final class PackedGlyphs {
    private static final Map<GlyphPage, WeakReference<GlyphPage>> SHARED = new WeakHashMap<>();

    private final GlyphPage[] pages;

    private record Lines(GlyphPage page, int slot) implements UnihexProvider.LineData {
        @Override public int line(int index) { return page.line(slot, index); }
        @Override public int bitWidth() { return page.bitWidth(slot); }
    }

    /** The game's letter record is not visible from outside its file. */
    private static final class Maker {
        static final Constructor<?> GLYPH = find();

        private static Constructor<?> find() {
            try {
                Class<?> type = Class.forName(UnihexProvider.class.getName() + "$Glyph", false, UnihexProvider.class.getClassLoader());
                Constructor<?> made = type.getDeclaredConstructor(UnihexProvider.LineData.class, int.class, int.class);
                made.setAccessible(true);
                return made;
            } catch (ReflectiveOperationException | RuntimeException e) {
                SpeedFeature.fail(SpeedFeature.MEM_GLYPHS, e);
                return null;
            }
        }
    }

    private PackedGlyphs(GlyphPage[] pages) {
        this.pages = pages;
    }

    /** Null when anything is not the game's own kind; the game's table then stays. {@code empty} marks unused blocks. */
    public static PackedGlyphs of(Object[][] blocks, Object[] empty) {
        if (Maker.GLYPH == null) return null;
        GlyphPage[] pages = new GlyphPage[blocks.length];
        int[] lines = new int[GlyphPage.LINES];
        for (int b = 0; b < blocks.length; b++) {
            Object[] block = blocks[b];
            if (block == empty) continue;
            if (block.length != GlyphPage.SIZE) return null;
            GlyphPage.Builder page = new GlyphPage.Builder();
            for (int slot = 0; slot < GlyphPage.SIZE; slot++) {
                Object glyph = block[slot];
                if (glyph == null) continue;
                if (glyph.getClass() != Maker.GLYPH.getDeclaringClass() || !(glyph instanceof UnihexGlyphAccessor parts)) return null;
                UnihexProvider.LineData contents = parts.lads$speed$memb$contents();
                for (int l = 0; l < GlyphPage.LINES; l++) lines[l] = contents.line(l);
                if (!page.add(slot, contents.bitWidth(), parts.lads$speed$memb$left(), parts.lads$speed$memb$right(), lines)) return null;
            }
            if (!page.isEmpty()) pages[b] = shared(page.build());
        }
        return new PackedGlyphs(pages);
    }

    private static GlyphPage shared(GlyphPage page) {
        synchronized (SHARED) {
            WeakReference<GlyphPage> held = SHARED.get(page);
            GlyphPage same = held == null ? null : held.get();
            if (same != null) return same;
            SHARED.put(page, new WeakReference<>(page));
            return page;
        }
    }

    public UnbakedGlyph get(int codepoint) {
        int b = codepoint >> 8, slot = codepoint & 0xFF;
        if (b < 0 || b >= pages.length || pages[b] == null || !pages[b].has(slot)) return null;
        GlyphPage page = pages[b];
        try {
            return (UnbakedGlyph) Maker.GLYPH.newInstance(new Lines(page, slot), page.left(slot), page.right(slot));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Lads speed: packed letter " + codepoint, e);
        }
    }

    public IntSet codepoints() {
        IntOpenHashSet all = new IntOpenHashSet();
        for (int b = 0; b < pages.length; b++) {
            if (pages[b] == null) continue;
            for (int slot = 0; slot < GlyphPage.SIZE; slot++) if (pages[b].has(slot)) all.add(b << 8 | slot);
        }
        return all;
    }
}
