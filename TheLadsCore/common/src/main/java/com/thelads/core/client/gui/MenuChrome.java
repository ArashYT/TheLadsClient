package com.thelads.core.client.gui;

import com.thelads.core.client.bridge.LadsGraphics;
import com.thelads.core.client.title.TitleScreenTheme;
import com.thelads.core.config.Module;
import com.thelads.core.config.PackProfile;
import java.util.List;
import static com.thelads.core.client.gui.MenuGraphics.*;

/** Pieces both module-menu layouts share: logo, search, tabs, text buttons, the close chip, switches and module icons. */
final class MenuChrome {
    private MenuChrome() {}
    static final int TEXT = LadsPalette.TEXT, MUTED = LadsPalette.MENU_MUTED, ACCENT = LadsPalette.ACCENT;
    static final String LOGO = "The Lads";

    static int textY(LadsGraphics g, int y, int h) { return y + (h - g.fontHeight()) / 2 + 1; }

    /** A 1 px frame (focus and hover outlines). */
    static void outline(LadsGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y + 1, x + 1, y + h - 1, color);
        g.fill(x + w - 1, y + 1, x + w, y + h - 1, color);
    }

    /** Width of the badge + "The Lads" logo mark. */
    static int logoWidth(LadsGraphics g) { return 17 + g.textWidth(LOGO); }

    /** Badge icon + "The Lads" in the accent color. Returns its width. */
    static int logo(LadsGraphics g, int x, int y, int h) {
        int cell = com.thelads.core.client.bridge.IconAtlas.cell("module:Lads Badge");
        if (LadsPalette.PACK) SunflowerDecor.corner(g, x, y + (h - 12) / 2, 12); // the pack's badge
        else if (cell >= 0) g.drawIcon(cell, x, y + (h - 12) / 2, 12, ACCENT);
        g.drawText(LOGO, x + 17, textY(g, y, h), ACCENT);
        return logoWidth(g);
    }

    /** The search field: click (or Ctrl+F) to type; it looks in every tab. */
    static void search(LadsSettingsScreen s, LadsGraphics g, int x, int y, int w, int h, int mx, int my) {
        search(s, g, x, y, w, h, LadsPalette.MENU_FIELD, mx, my);
    }

    static void search(LadsSettingsScreen s, LadsGraphics g, int x, int y, int w, int h, int bg, int mx, int my) {
        LadsSettingsScreen.Rect r = new LadsSettingsScreen.Rect(x, y, w, h);
        boolean editing = s.editingSearch();
        float hover = s.hover("search", r.contains(mx, my) || s.focused("search"));
        if (editing || s.focused("search")) round(g, x - 1, y - 1, w + 2, h + 2, LadsPalette.TILE_OUTLINE, 4);
        round(g, x, y, w, h, mix(bg, LadsPalette.MENU_LINE, hover * .6f), 4);
        TitleScreenTheme.icon(g, "search", x + 6, y + (h - 9) / 2, 9, MUTED);
        String text = s.searchText(g, w - 26);
        if (text.isEmpty() && !editing) g.drawText(fit(g, "Search " + s.moduleTotal() + " modules", w - 26), x + 20, textY(g, y, h), MUTED);
        else g.drawText(text, x + 20, textY(g, y, h), TEXT);
        s.add("search", "Search modules", r, s::beginSearch, true);
    }

    private static int tabsWidth(LadsGraphics g, boolean shortLabels, int gap) {
        int total = -gap;
        for (String tab : ModuleGroups.TABS) total += g.textWidth(shortLabels ? ModuleGroups.shortTab(tab) : tab) + gap;
        return total;
    }

    /** The eight tabs as a text row with a line under the open one. Narrow windows get tighter gaps, short labels, then a second row. Returns its height. */
    static int tabs(LadsSettingsScreen s, LadsGraphics g, int x, int y, int w, int mx, int my) {
        boolean shortLabels = false;
        int gap = 18;
        if (tabsWidth(g, false, gap) > w) gap = 10;
        if (tabsWidth(g, false, gap) > w) shortLabels = true;
        if (tabsWidth(g, true, gap) > w) gap = 6;
        int rowH = 14, cx = x, cy = y;
        for (String tab : ModuleGroups.TABS) {
            String label = shortLabels ? ModuleGroups.shortTab(tab) : tab, id = "category:" + tab;
            int tw = g.textWidth(label);
            if (cx > x && cx + tw > x + w) { cx = x; cy += rowH; }
            LadsSettingsScreen.Rect r = new LadsSettingsScreen.Rect(cx - 3, cy - 3, tw + 6, rowH);
            boolean selected = tab.equals(s.tab()) && !s.searching() && !s.favoritesOnly();
            float hover = s.hover(id, r.contains(mx, my) || s.focused(id));
            if (s.focused(id)) outline(g, r.x(), r.y(), r.width(), r.height(), LadsPalette.TILE_OUTLINE);
            g.drawText(label, cx, cy, selected ? TEXT : mix(MUTED, TEXT, hover * .7f));
            if (selected) g.fill(cx, cy + g.fontHeight() + 1, cx + tw, cy + g.fontHeight() + 2, TEXT);
            s.add(id, tab, r, () -> s.selectTab(tab), true);
            cx += tw + gap;
        }
        return cy + rowH - y;
    }

    static int buttonWidth(LadsGraphics g, String label) { return 17 + g.textWidth(label); }

    static int hudButtonWidth(LadsGraphics g) { return PackProfile.active() ? g.textWidth(PackProfile.HUD_LOCKED) : buttonWidth(g, "Move HUD"); }

    /** Move HUD, or where a pack fixes the HUD the words saying so (nothing to press). */
    static void hudButton(LadsSettingsScreen s, LadsGraphics g, int x, int y, int h, int mx, int my) {
        if (PackProfile.active()) g.drawText(PackProfile.HUD_LOCKED, x, textY(g, y, h), MUTED);
        else textButton(s, g, "hud", "Move HUD", "expand", x, y, h, s::moveHud, mx, my, false);
    }

    /** Icon + label link (Move HUD, More). x is where the icon starts. */
    static void textButton(LadsSettingsScreen s, LadsGraphics g, String id, String label, String icon, int x, int y, int h, Runnable action, int mx, int my, boolean selected) {
        LadsSettingsScreen.Rect r = new LadsSettingsScreen.Rect(x - 2, y, buttonWidth(g, label), h);
        float hover = s.hover(id, r.contains(mx, my) || s.focused(id));
        if (hover > .01f || selected) round(g, r.x(), r.y(), r.width(), r.height(), mix(LadsPalette.TILE_OFF, LadsPalette.MENU_SELECTED, selected ? 1 : hover), 4);
        if (s.focused(id)) outline(g, r.x() - 1, r.y() - 1, r.width() + 2, r.height() + 2, LadsPalette.TILE_OUTLINE);
        int color = selected ? TEXT : mix(MUTED, TEXT, hover);
        TitleScreenTheme.icon(g, icon, x + 1, y + (h - 9) / 2, 9, color);
        g.drawText(label, x + 14, textY(g, y, h), color);
        s.add(id, label, r, action, true);
    }

    /** The small cross that closes the menu (Esc does too). */
    static void close(LadsSettingsScreen s, LadsGraphics g, int x, int y, int size, int mx, int my) {
        LadsSettingsScreen.Rect r = new LadsSettingsScreen.Rect(x, y, size, size);
        float hover = s.hover("close", r.contains(mx, my) || s.focused("close"));
        round(g, x, y, size, size, mix(LadsPalette.MENU_FIELD, LadsPalette.MENU_LINE, hover), 5);
        if (s.focused("close")) outline(g, x - 1, y - 1, size + 2, size + 2, LadsPalette.TILE_OUTLINE);
        TitleScreenTheme.icon(g, "cross-small", x + (size - 9) / 2, y + (size - 9) / 2, 9, mix(MUTED, TEXT, hover));
        s.add("close", "Close", r, s::close, true);
    }

    /** 20x10 switch: green when on; a blocked module gets a dark red track with a red knob. */
    static void toggleSwitch(LadsGraphics g, int x, int y, boolean on, boolean blocked) {
        round(g, x, y, 20, 10, blocked ? LadsPalette.CARD_OFF : on ? LadsPalette.MENU_ON : LadsPalette.SWITCH_OFF, 5);
        int knob = blocked ? ACCENT : on ? 0xFFFFFFFF : LadsPalette.SWITCH_KNOB_OFF, kx = on && !blocked ? x + 12 : x + 2;
        g.fill(kx + 1, y + 2, kx + 5, y + 8, knob);
        g.fill(kx, y + 3, kx + 6, y + 7, knob);
    }

    /** The 5 px green dot of a tile that is on. */
    static void dot(LadsGraphics g, int x, int y, int color) {
        g.fill(x + 1, y, x + 4, y + 5, color);
        g.fill(x, y + 1, x + 5, y + 4, color);
    }

    /** The module's own icon; without one, its first letter. */
    static void moduleIcon(LadsGraphics g, Module m, int x, int y, int size, int color) {
        int cell = com.thelads.core.client.bridge.IconAtlas.cell("module:" + m.getName());
        if (cell >= 0 && g.drawIcon(cell, x, y, size, color)) return;
        String letter = ModuleGroups.label(m.getName()).substring(0, 1).toUpperCase(java.util.Locale.ROOT);
        g.drawCenteredText(letter, x + size / 2, y + (size - g.fontHeight()) / 2 + 1, color);
    }

    /** Count of entries that are on among the rows (the "N on" under a title). */
    static int onCount(LadsSettingsScreen s, List<LadsSettingsScreen.Line> lines) {
        int n = 0;
        for (LadsSettingsScreen.Line line : lines) if (line instanceof LadsSettingsScreen.Row row && s.entryOf(row).on()) n++;
        return n;
    }
}
