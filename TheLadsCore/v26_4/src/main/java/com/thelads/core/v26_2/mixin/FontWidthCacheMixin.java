package com.thelads.core.v26_2.mixin;

import com.thelads.core.perf.FontWidthCache;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.PlainTextContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Global text-width cache (FontWidthCache; 26.4).
 * Intercepts both {@code Font.width(String)} and {@code Font.width(FormattedText)} using immutable
 * value keys (plain text + bold + font descriptor) so HUD, scoreboard, chat, and screen layouts
 * skip redundant codepoint width scans without risking stale widths on mutated {@code MutableComponent}s.
 *
 * <p>Kill switch: {@code -Dlads.fontWidthCache=false}.
 */
@Mixin(Font.class)
public abstract class FontWidthCacheMixin {
    @Unique private static final int MAX_CACHED_FORMATTED_CHARS = 256;
    @Unique private static final int MAX_CACHED_SEGMENTS = 12;
    @Unique private static final ThreadLocal<Object> LADS_PENDING_FORMATTED_KEY = new ThreadLocal<>();

    @Unique
    private boolean lads$isPrimaryFont() {
        Minecraft mc = Minecraft.getInstance();
        return mc == null || mc.font == null || (Object) this == mc.font;
    }

    @Inject(method = "width(Ljava/lang/String;)I", at = @At("HEAD"), cancellable = true)
    private void lads$cachedWidth(String text, CallbackInfoReturnable<Integer> cir) {
        if (!FontWidthCache.isEnabled() || text == null || !lads$isPrimaryFont()) return;
        Integer cached = FontWidthCache.get(text);
        if (cached != null) cir.setReturnValue(cached);
    }

    @Inject(method = "width(Ljava/lang/String;)I", at = @At("RETURN"))
    private void lads$storeWidth(String text, CallbackInfoReturnable<Integer> cir) {
        if (cir.isCancelled() || !FontWidthCache.isEnabled() || text == null || !lads$isPrimaryFont()) return;
        Integer val = cir.getReturnValue();
        if (val != null) {
            FontWidthCache.put(text, val);
        }
    }

    @Inject(method = "width(Lnet/minecraft/network/chat/FormattedText;)I", at = @At("HEAD"), cancellable = true)
    private void lads$cachedFormattedWidth(FormattedText text, CallbackInfoReturnable<Integer> cir) {
        LADS_PENDING_FORMATTED_KEY.remove();
        if (!FontWidthCache.isEnabled() || text == null || !lads$isPrimaryFont()) return;
        Object key = lads$buildFormattedKey(text);
        if (key == null) return;
        Integer cached = FontWidthCache.getKey(key);
        if (cached != null) {
            cir.setReturnValue(cached);
        } else {
            LADS_PENDING_FORMATTED_KEY.set(key);
        }
    }

    @Inject(method = "width(Lnet/minecraft/network/chat/FormattedText;)I", at = @At("RETURN"))
    private void lads$storeFormattedWidth(FormattedText text, CallbackInfoReturnable<Integer> cir) {
        Object key = LADS_PENDING_FORMATTED_KEY.get();
        if (key == null) return;
        LADS_PENDING_FORMATTED_KEY.remove();
        if (cir.isCancelled() || !FontWidthCache.isEnabled()) return;
        Integer val = cir.getReturnValue();
        if (val != null) {
            FontWidthCache.putKey(key, val);
        }
    }

    /**
     * Builds an immutable value key capturing every attribute that affects glyph advance width
     * in {@code Font} ({@code text}, {@code style.isBold()}, {@code style.getFont()}).
     * Returns {@code null} for overly long or deeply segmented texts so they compute uncached.
     */
    @Unique
    private static Object lads$buildFormattedKey(FormattedText text) {
        if (text instanceof Component comp
                && comp.getSiblings().isEmpty()
                && comp.getContents() instanceof PlainTextContents.LiteralContents lit) {
            String raw = lit.text();
            if (raw.length() > MAX_CACHED_FORMATTED_CHARS) return null;
            Style style = comp.getStyle();
            FontDescription font = style.getFont();
            boolean bold = style.isBold();
            if (!bold && FontDescription.DEFAULT.equals(font)) {
                return raw;
            }
            return new FontWidthCache.StyledTextKey(raw, bold, font);
        }

        List<FontWidthCache.StyledTextKey> segments = new ArrayList<>(4);
        int[] totalChars = new int[1];
        Optional<Boolean> aborted = text.visit((style, str) -> {
            if (str.isEmpty()) return Optional.empty();
            totalChars[0] += str.length();
            if (totalChars[0] > MAX_CACHED_FORMATTED_CHARS || segments.size() >= MAX_CACHED_SEGMENTS) {
                return Optional.of(Boolean.TRUE);
            }
            segments.add(new FontWidthCache.StyledTextKey(str, style.isBold(), style.getFont()));
            return Optional.empty();
        }, Boolean.TRUE, Style.EMPTY);

        if (aborted.isPresent()) return null;
        if (segments.isEmpty()) return "";
        if (segments.size() == 1) {
            FontWidthCache.StyledTextKey only = segments.get(0);
            if (!only.bold() && FontDescription.DEFAULT.equals(only.font())) {
                return only.text();
            }
            return only;
        }
        return List.copyOf(segments);
    }
}
