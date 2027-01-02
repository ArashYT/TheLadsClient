package com.thelads.core.v26_2.speed.boot;

import com.google.common.collect.Lists;
import com.mojang.blaze3d.font.GlyphProvider;
import com.mojang.blaze3d.font.SpaceProvider;
import com.mojang.blaze3d.font.UnbakedGlyph;
import com.thelads.core.perf.speed.SpeedFeature;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntIterator;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.gui.font.AllMissingGlyphProvider;
import net.minecraft.client.gui.font.FontOption;
import net.minecraft.client.gui.font.glyphs.SpecialGlyphs;
import net.minecraft.client.gui.font.providers.BitmapProvider;
import net.minecraft.client.gui.font.providers.UnihexProvider;
import net.minecraft.util.Mth;

/**
 * Method by vancevoj (Antimatter), rebuilt for Lads. On the game thread every font looks at each of its glyphs to find the
 * providers in use and the glyphs of each width. The same work is done here on the loading threads, for the font options of
 * that moment; the game thread takes it when the providers and the options are still the same ones.
 */
public final class FontPrep {
    /** What one font's selection comes to. */
    public record Ready(List<GlyphProvider.Conditional> from, Set<FontOption> options, List<GlyphProvider> providers, Int2ObjectMap<IntList> byWidth, int glyphs) {}

    /** Small fonts that are compared with the game's own selection. */
    private static final int CHECKS = 2, CHECK_GLYPHS = 3000;
    private static final AtomicInteger CHECKED = new AtomicInteger();
    private static final List<Ready> READY = new ArrayList<>();
    private static volatile Set<FontOption> options;

    private FontPrep() {}

    /** A new reload starts. */
    public static void begin(Set<FontOption> current) {
        end();
        options = Set.copyOf(current);
    }

    public static void end() {
        options = null;
        synchronized (READY) { READY.clear(); }
    }

    /**
     * Whether looking up a glyph in all of these is a plain read, so that the game's round over every glyph (meant to load
     * the slow ones early) does nothing.
     */
    public static boolean plain(List<GlyphProvider.Conditional> providers) {
        for (GlyphProvider.Conditional c : providers) {
            Class<?> type = c.provider().getClass();
            if (type != BitmapProvider.class && type != UnihexProvider.class && type != SpaceProvider.class && type != AllMissingGlyphProvider.class) return false;
        }
        return true;
    }

    /** @param loaded as the font manager holds them: the one asked first is the last */
    public static void prepare(List<GlyphProvider.Conditional> loaded) {
        Set<FontOption> wanted = options;
        if (wanted == null) return;
        try {
            Ready ready = select(List.copyOf(Lists.reverse(loaded)), wanted);
            synchronized (READY) {
                if (options == wanted) READY.add(ready);
            }
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.BOOT_FONT_PREP, t);
        }
    }

    private static Ready select(List<GlyphProvider.Conditional> from, Set<FontOption> options) {
        List<GlyphProvider> candidates = new ArrayList<>();
        IntSet glyphs = new IntOpenHashSet(); // filled in the game's order: the lists below come out in the same order too
        for (GlyphProvider.Conditional c : from) {
            if (!c.filter().apply(options)) continue;
            candidates.add(c.provider());
            glyphs.addAll(c.provider().getSupportedGlyphs());
        }
        Set<GlyphProvider> used = new HashSet<>();
        Int2ObjectMap<IntList> byWidth = new Int2ObjectOpenHashMap<>();
        for (IntIterator it = glyphs.iterator(); it.hasNext(); ) {
            int codepoint = it.nextInt();
            for (GlyphProvider p : candidates) {
                UnbakedGlyph glyph = p.getGlyph(codepoint);
                if (glyph == null) continue;
                used.add(p);
                if (glyph.info() != SpecialGlyphs.MISSING) {
                    int width = Mth.ceil(glyph.info().getAdvance(false));
                    IntList list = byWidth.get(width);
                    if (list == null) byWidth.put(width, list = new IntArrayList());
                    list.add(codepoint);
                }
                break;
            }
        }
        return new Ready(from, options, candidates.stream().filter(used::contains).toList(), byWidth, glyphs.size());
    }

    /** The prepared selection for exactly these providers and options (given away once), or null. */
    public static Ready take(List<GlyphProvider.Conditional> providers, Set<FontOption> options) {
        if (!SpeedFeature.BOOT_FONT_PREP.on()) return null;
        synchronized (READY) {
            for (Iterator<Ready> it = READY.iterator(); it.hasNext(); ) {
                Ready r = it.next();
                if (!same(r.from, providers) || !r.options.equals(options)) continue;
                it.remove();
                return r;
            }
        }
        return null;
    }

    private static boolean same(List<GlyphProvider.Conditional> a, List<GlyphProvider.Conditional> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) if (a.get(i) != b.get(i)) return false;
        return true;
    }

    public static boolean check(Ready r) {
        return r.glyphs <= CHECK_GLYPHS && CHECKED.get() < CHECKS && CHECKED.incrementAndGet() <= CHECKS;
    }
}
