package com.thelads.core.v26_2.speed.text;

import com.mojang.blaze3d.systems.RenderSystem;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.perf.speed.simb.Sample;
import com.thelads.core.perf.speed.text.ContentKey;
import com.thelads.core.perf.speed.text.TextMemory;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.EmptyArea;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.gui.font.glyphs.BakedSheetGlyph;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.FormattedCharSink;

/**
 * Keeps prepared texts of the game's own font. The key is the content itself (every character with its style, the place and
 * the colours), never the identity of the sequence, so a sequence that changes its answer is simply another text.
 * Render thread only. Left to the game: scrambled text (random glyphs), sprites and player heads in text, other fonts.
 */
public final class KeptLayouts {
    private static final int SHADOW = 1, INCLUDE_EMPTY = 2, OUTLINE = 4;
    private static final int HEADER = 5, MAX_CHARS = 256, MAX_STYLES = 32;
    private static final int STYLE = -1, LINE_START = 1 << 30; // code points stay below both
    /** Glyphs, lines and empty areas in one of the two generations. */
    private static final int GENERATION = 24_000;

    /** What the game would do; asked with another sequence of the same content when the result is to be kept. */
    @FunctionalInterface
    public interface Vanilla {
        Font.PreparedText prepare(FormattedCharSequence text);
    }

    /** @param text null when this content must be left to the game */
    private record Kept(Font.PreparedText text) {}

    private static final Kept LEFT = new Kept(null);
    private static final Sample CHECK = new Sample(64, 1024);
    private static final TextMemory<Kept> MEMORY = new TextMemory<>(GENERATION);
    private static final Probe PROBE = new Probe();
    private static Font owner;
    private static int epoch;
    private static boolean busy;

    private KeptLayouts() {}

    public static Font.PreparedText text(Font font, FormattedCharSequence text, float x, float y, int color, boolean shadow,
            boolean includeEmpty, int background, Vanilla vanilla) {
        return keep(font, text, x, y, color, background, (shadow ? SHADOW : 0) | (includeEmpty ? INCLUDE_EMPTY : 0), vanilla);
    }

    public static Font.PreparedText outline(Font font, FormattedCharSequence text, float x, float y, int color, Vanilla vanilla) {
        return keep(font, text, x, y, color, 0, OUTLINE, vanilla);
    }

    private static Font.PreparedText keep(Font font, FormattedCharSequence text, float x, float y, int color, int background,
            int flags, Vanilla vanilla) {
        if (!SpeedFeature.TEXT_LAYOUT.on() || !RenderSystem.isOnRenderThread() || busy) return vanilla.prepare(text);
        Font.PreparedText kept = null;
        busy = true;
        try {
            if (usable(font)) kept = find(text, x, y, color, background, flags, vanilla);
        } catch (Throwable t) {
            forget(t);
        } finally {
            busy = false;
        }
        return kept != null ? kept : vanilla.prepare(text);
    }

    private static boolean usable(Font font) {
        int now = GlyphEpoch.now();
        if (now == 0 || font.getClass() != Font.class || font != Minecraft.getInstance().font) return false;
        if (owner != font || epoch != now) {
            MEMORY.clear();
            owner = font;
            epoch = now;
        }
        return true;
    }

    private static Font.PreparedText find(FormattedCharSequence text, float x, float y, int color, int background, int flags,
            Vanilla vanilla) {
        ContentKey key = PROBE.read(text, x, y, color, background, flags);
        if (key == null) return null;
        Kept kept = MEMORY.get(key);
        if (kept == null) {
            if (MEMORY.seenBefore(key)) store(key.copy(), vanilla);
            return null;
        }
        if (kept.text == null || !CHECK.next()) return kept.text;
        Font.PreparedText fresh = vanilla.prepare(text);
        if (!parts(fresh).equals(parts(kept.text)) || !Objects.equals(fresh.bounds(), kept.text.bounds())) {
            forget(new IllegalStateException("kept text layout differs from the game's"));
        }
        return fresh;
    }

    /** Laid out from the key, not from the caller's sequence: what is kept then always belongs to its key. */
    private static void store(ContentKey key, Vanilla vanilla) {
        Font.PreparedText text = vanilla.prepare(sink -> replay(key, sink));
        List<Object> parts = parts(text);
        boolean plain = GlyphEpoch.now() == epoch;
        for (Object part : parts) {
            // Other glyphs (sprites, other mods) may look at more than the key holds.
            if (!(part instanceof EmptyArea) && part.getClass().getNestHost() != BakedSheetGlyph.class) plain = false;
        }
        if (plain) MEMORY.put(key, new Kept(text), parts.size() + 8);
        else MEMORY.put(key, LEFT, 8);
    }

    private static boolean replay(ContentKey key, FormattedCharSink sink) {
        Style style = Style.EMPTY;
        int styles = 0;
        for (int i = HEADER; i < key.numbers(); i++) {
            int number = key.numberAt(i);
            if (number == STYLE) style = (Style) key.itemAt(styles++);
            else if (!sink.accept((number & LINE_START) != 0 ? 0 : 1, style, number & ~LINE_START)) return false;
        }
        return true;
    }

    /** Everything a prepared text draws, in order. The parts are records, so equal parts draw the same. */
    private static List<Object> parts(Font.PreparedText text) {
        List<Object> parts = new ArrayList<>();
        text.visit(new Font.GlyphVisitor() {
            @Override
            public void acceptRenderable(TextRenderable renderable) { parts.add(renderable); }

            @Override
            public void acceptEmptyArea(EmptyArea empty) { parts.add(empty); }
        });
        return parts;
    }

    private static void forget(Throwable why) {
        MEMORY.clear();
        SpeedFeature.fail(SpeedFeature.TEXT_LAYOUT, why);
    }

    /** Equal styles give equal numbers; the full comparison is left to {@link Style#equals}. */
    static int styleHash(Style style) {
        TextColor color = style.getColor();
        return (color == null ? 0 : color.getValue() * 31 + 1) * 31 + (style.isBold() ? 1 : 0);
    }

    private static final class Probe implements FormattedCharSink {
        private final ContentKey key = new ContentKey(HEADER + MAX_CHARS + MAX_STYLES, MAX_STYLES);
        private Style style;
        private boolean refused;

        /** @return null when this text is not kept */
        ContentKey read(FormattedCharSequence text, float x, float y, int color, int background, int flags) {
            key.clear();
            style = null;
            refused = false;
            key.number(Float.floatToRawIntBits(x));
            key.number(Float.floatToRawIntBits(y));
            key.number(color);
            key.number(background);
            key.number(flags);
            text.accept(this);
            return refused || style == null ? null : key;
        }

        @Override
        public boolean accept(int position, Style next, int codepoint) {
            if (refused) return false;
            if (next != style) {
                if (style == null || !next.equals(style)) {
                    if (next.isObfuscated() || next.getHoverEvent() != null || !(next.getFont() instanceof FontDescription.Resource)
                            || !key.number(STYLE) || !key.item(next, styleHash(next))) return refuse();
                }
                style = next;
            }
            return codepoint >= 0 && codepoint < LINE_START && key.number(position == 0 ? codepoint | LINE_START : codepoint) || refuse();
        }

        private boolean refuse() {
            refused = true;
            return false;
        }
    }
}
