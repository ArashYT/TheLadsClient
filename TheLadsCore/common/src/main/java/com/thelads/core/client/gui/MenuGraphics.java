package com.thelads.core.client.gui;

import com.thelads.core.client.bridge.LadsGraphics;
import com.thelads.core.client.title.ButtonIcons;
import com.thelads.core.client.title.TitleScreenTheme;
import java.util.ArrayList;
import java.util.List;

public final class MenuGraphics {
    static final int BG = LadsPalette.BACKGROUND, PANEL = LadsPalette.PANEL, CARD = LadsPalette.CARD;
    static final int TEXT = LadsPalette.TEXT, MUTED = LadsPalette.MUTED, ACCENT = LadsPalette.ACCENT;
    private MenuGraphics() {}
    public static int mix(int from, int to, float progress) {
        float t = Math.max(0, Math.min(1, progress));
        int result = 0;
        for (int shift = 0; shift <= 24; shift += 8)
            result |= Math.round(((from >>> shift) & 255) * (1 - t) + ((to >>> shift) & 255) * t) << shift;
        return result;
    }
    /** A rounded box with corners up to radius px (round() stops at 4): one fill per corner row plus the middle. */
    public static void round(LadsGraphics g, int x, int y, int w, int h, int color, int radius) {
        if (w <= 0 || h <= 0 || (color >>> 24) == 0) return;
        int r = Math.min(radius, Math.min(w, h) / 2);
        if (r <= 4) { round(g, x, y, w, h, color); return; }
        for (int i = 0; i < r; i++) {
            double dy = r - i - .5;
            int inset = (int)Math.round(r - Math.sqrt(r * r - dy * dy));
            g.fill(x + inset, y + i, x + w - inset, y + i + 1, color);
            g.fill(x + inset, y + h - i - 1, x + w - inset, y + h - i, color);
        }
        g.fill(x, y + r, x + w, y + h - r, color);
    }
    public static void round(LadsGraphics g, int x, int y, int w, int h, int color) {
        if (w <= 0 || h <= 0 || (color >>> 24) == 0) return;
        int r = Math.min(4, Math.min(w, h) / 2);
        if (r >= 2) {
            // Same pixels as the column + corner pieces below (rows inset 2, 1, then full width), in 5 fills instead of 3 + 4r:
            // on 26.3 every fill scans the GUI layer for overlaps.
            g.fill(x + 2, y, x + w - 2, y + 1, color);
            g.fill(x + 1, y + 1, x + w - 1, y + 2, color);
            g.fill(x, y + 2, x + w, y + h - 2, color);
            g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, color);
            g.fill(x + 2, y + h - 1, x + w - 2, y + h, color);
            return;
        }
        g.fill(x + r, y, x + w - r, y + h, color);
        g.fill(x, y + r, x + r, y + h - r, color);
        g.fill(x + w - r, y + r, x + w, y + h - r, color);
        for (int i = 0; i < r; i++) {
            int inset = i == 0 ? 2 : i == 1 ? 1 : 0;
            g.fill(x + inset, y + i, x + r, y + i + 1, color);
            g.fill(x + w - r, y + i, x + w - inset, y + i + 1, color);
            g.fill(x + inset, y + h - i - 1, x + r, y + h - i, color);
            g.fill(x + w - r, y + h - i - 1, x + w - inset, y + h - i, color);
        }
    }
    public static void roundLeft(LadsGraphics g, int x, int y, int w, int h, int color) {
        if (w <= 0 || h <= 0 || (color >>> 24) == 0) return;
        int r = Math.min(4, Math.min(w, h) / 2);
        g.fill(x + r, y, x + w, y + h, color);
        g.fill(x, y + r, x + r, y + h - r, color);
        for (int i = 0; i < r; i++) {
            int inset = i == 0 ? 2 : i == 1 ? 1 : 0;
            g.fill(x + inset, y + i, x + r, y + i + 1, color);
            g.fill(x + inset, y + h - i - 1, x + r, y + h - i, color);
        }
    }
    public static void roundRight(LadsGraphics g, int x, int y, int w, int h, int color) {
        if (w <= 0 || h <= 0 || (color >>> 24) == 0) return;
        int r = Math.min(4, Math.min(w, h) / 2);
        g.fill(x, y, x + w - r, y + h, color);
        g.fill(x + w - r, y + r, x + w, y + h - r, color);
        for (int i = 0; i < r; i++) {
            int inset = i == 0 ? 2 : i == 1 ? 1 : 0;
            g.fill(x + w - r, y + i, x + w - inset, y + i + 1, color);
            g.fill(x + w - r, y + h - i - 1, x + w - inset, y + h - i, color);
        }
    }
    /**
     * A button's label centred on cx, its text top at y, with the icon of its label (the given icon name, else ButtonIcons) before it, the
     * two centred together. Where there is no icon, or both do not fit a button width wide, only the label, as it was.
     */
    public static void iconLabel(LadsGraphics g, String label, String icon, int cx, int y, int width, int color) {
        iconLabel(g, label, icon, cx, y, width, color, com.thelads.core.config.HudSettings.getInstance().isTextShadow());
    }
    public static void iconLabel(LadsGraphics g, String label, String icon, int cx, int y, int width, int color, boolean shadow) {
        if (ButtonIcons.hasPackIcon(label)) icon = null; // the resource pack's own icon is in the label already
        else if (icon == null) icon = ButtonIcons.of(null, label);
        int textWidth = g.textWidth(label), size = g.fontHeight(), gap = TitleScreenTheme.LABEL_ICON_GAP;
        if (icon == null || label.isEmpty() || !TitleScreenTheme.iconFits(width, textWidth)) {
            g.drawCenteredText(label, cx, y, color, shadow);
            return;
        }
        TitleScreenTheme.icon(g, icon, cx - (size + gap + textWidth) / 2, y, size, color);
        g.drawCenteredText(label, cx + (size + gap) / 2, y, color, shadow);
    }
    public static String fit(LadsGraphics g, String text, int width) {
        if (width <= 0) return "";
        if (g.textWidth(text) <= width) return text;
        int low = 1, high = text.length(), best = 0;
        while (low <= high) {
            int middle = (low + high) >>> 1, end = middle;
            if (end > 0 && Character.isHighSurrogate(text.charAt(end - 1))) end--;
            if (g.textWidth(text.substring(0, end) + "...") <= width) {
                best = end;
                low = middle + 1;
            } else high = middle - 1;
        }
        return best == 0 ? "" : text.substring(0, best) + "...";
    }
    static int wrap(LadsGraphics g, String text, int x, int y, int width, int maxLines, int color) {
        List<String> lines = lines(g, text, width, maxLines);
        for (int i = 0; i < lines.size(); i++) g.drawText(lines.get(i), x, y + i * 12, color);
        return lines.size() * 12;
    }
    /** Word-wrapped lines (12 px apart when drawn), each fitted to the width. */
    public static List<String> lines(LadsGraphics g, String text, int width, int maxLines) {
        List<String> lines = new ArrayList<>(); String line = "";
        for (String word : text.split(" ")) {
            String candidate = line.isEmpty() ? word : line + " " + word;
            if (g.textWidth(candidate) > width && !line.isEmpty()) {
                lines.add(fit(g, line, width));
                if (lines.size() >= maxLines) return lines;
                line = word;
            } else line = candidate;
        }
        if (lines.size() < maxLines && !line.isEmpty()) lines.add(fit(g, line, width));
        return lines;
    }
}
