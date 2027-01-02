package com.thelads.core.v26_2.speed.text;

import com.mojang.blaze3d.systems.RenderSystem;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.perf.speed.simb.Sample;
import com.thelads.core.perf.speed.text.ContentKey;
import com.thelads.core.perf.speed.text.TextMemory;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.FormattedCharSink;
import net.minecraft.util.Unit;

/**
 * Keeps the reading order (right-to-left runs, Arabic shaping) of texts. It depends only on the styled pieces of the text
 * and on the language object, so those pieces are the key. Render thread only.
 */
public final class KeptOrder {
    private static final int MAX_PIECES = 32, MAX_LENGTH = 512;
    /** Characters in one of the two generations. */
    private static final int GENERATION = 48_000;

    private static final Sample CHECK = new Sample(64, 1024);
    private static final TextMemory<FormattedCharSequence> MEMORY = new TextMemory<>(GENERATION);
    private static final Probe PROBE = new Probe();
    private static Object owner;
    private static boolean busy;

    private KeptOrder() {}

    public static FormattedCharSequence of(Object language, FormattedText text, Function<FormattedText, FormattedCharSequence> vanilla) {
        if (!SpeedFeature.TEXT_LAYOUT.on() || !RenderSystem.isOnRenderThread() || busy) return vanilla.apply(text);
        FormattedCharSequence kept = null;
        busy = true;
        try {
            if (owner != language) {
                MEMORY.clear();
                owner = language;
            }
            kept = find(text, vanilla);
        } catch (Throwable t) {
            forget(t);
        } finally {
            busy = false;
        }
        return kept != null ? kept : vanilla.apply(text);
    }

    private static FormattedCharSequence find(FormattedText text, Function<FormattedText, FormattedCharSequence> vanilla) {
        ContentKey key = PROBE.read(text);
        if (key == null) return null;
        FormattedCharSequence kept = MEMORY.get(key);
        if (kept == null) {
            if (MEMORY.seenBefore(key)) {
                ContentKey own = key.copy();
                MEMORY.put(own, vanilla.apply(replay(own)), PROBE.length + 8);
            }
            return null;
        }
        if (CHECK.next()) {
            FormattedCharSequence fresh = vanilla.apply(text);
            if (!chars(fresh).equals(chars(kept))) forget(new IllegalStateException("kept text order differs from the game's"));
            return fresh;
        }
        // Chat compares lines by identity, so equal texts must not become the same object.
        return kept == FormattedCharSequence.EMPTY ? kept : new Shared(kept);
    }

    private static FormattedText replay(ContentKey key) {
        List<FormattedText> pieces = new ArrayList<>();
        for (int i = 0; i < key.items(); i += 2) pieces.add(FormattedText.of((String) key.itemAt(i + 1), (Style) key.itemAt(i)));
        return FormattedText.composite(pieces);
    }

    private record Char(int position, Style style, int codepoint) {}

    private static List<Char> chars(FormattedCharSequence text) {
        List<Char> chars = new ArrayList<>();
        text.accept((position, style, codepoint) -> chars.add(new Char(position, style, codepoint)));
        return chars;
    }

    private static void forget(Throwable why) {
        MEMORY.clear();
        SpeedFeature.fail(SpeedFeature.TEXT_LAYOUT, why);
    }

    /** Not a record: two of these are never equal, like the game's own sequences. */
    private static final class Shared implements FormattedCharSequence {
        private final FormattedCharSequence kept;

        Shared(FormattedCharSequence kept) {
            this.kept = kept;
        }

        @Override
        public boolean accept(FormattedCharSink output) {
            return kept.accept(output);
        }
    }

    private static final class Probe implements FormattedText.StyledContentConsumer<Unit> {
        private final ContentKey key = new ContentKey(0, MAX_PIECES * 2);
        private boolean refused;
        private int length;

        /** @return null when this text is not kept */
        ContentKey read(FormattedText text) {
            key.clear();
            refused = false;
            length = 0;
            text.visitUnbounded(this, Style.EMPTY);
            return refused || length == 0 ? null : key;
        }

        @Override
        public Optional<Unit> accept(Style style, String contents) {
            length += contents.length();
            // What a hover event shows can change in place (an item), and the result carries the style.
            if (refused || length > MAX_LENGTH || style.getHoverEvent() != null
                    || !key.item(style, KeptLayouts.styleHash(style)) || !key.item(contents, contents.hashCode())) {
                refused = true;
                return FormattedText.STOP_ITERATION;
            }
            return Optional.empty();
        }
    }
}
