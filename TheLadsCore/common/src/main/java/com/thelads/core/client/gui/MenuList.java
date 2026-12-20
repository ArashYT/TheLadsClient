package com.thelads.core.client.gui;

import com.thelads.core.client.bridge.LadsGraphics;
import java.util.List;
import static com.thelads.core.client.gui.MenuGraphics.*;

/** Quiet List layout: a centred panel, tabs in a rail on the left, one row per module. The switch switches; the rest of the row opens settings. */
final class MenuList {
    private MenuList() {}
    private static final int RAIL = 124, ROW = 21;

    static void render(LadsSettingsScreen s, LadsGraphics g, int mx, int my) {
        int W = g.getScaledWidth(), H = g.getScaledHeight();
        int pw = Math.min(560, W - 16), ph = Math.min(316, H - 16);
        int px = (W - pw) / 2, py = (H - ph) / 2;
        round(g, px, py, pw, ph, LadsPalette.MENU_PANEL, 6);
        boolean rail = pw >= 440 && ph >= 250;
        List<LadsSettingsScreen.Line> lines = s.menuLines();
        int cx, cw, rowsY, rowsBottom;
        if (rail) {
            g.fill(px + RAIL, py, px + RAIL + 1, py + ph, LadsPalette.MENU_LINE);
            MenuChrome.logo(g, px + 16, py + 12, 16);
            for (int i = 0; i < ModuleGroups.TABS.size(); i++) {
                String tab = ModuleGroups.TABS.get(i), id = "category:" + tab;
                LadsSettingsScreen.Rect r = new LadsSettingsScreen.Rect(px + 8, py + 40 + i * 20, RAIL - 16, 20);
                boolean selected = tab.equals(s.tab()) && !s.searching() && !s.favoritesOnly();
                float hover = s.hover(id, r.contains(mx, my) || s.focused(id));
                if (selected || hover > .01f) round(g, r.x(), r.y(), r.width(), r.height(), mix(LadsPalette.MENU_ROW_HOVER, LadsPalette.MENU_SELECTED, selected ? 1 : hover * .6f), 5);
                if (s.focused(id)) MenuChrome.outline(g, r.x(), r.y(), r.width(), r.height(), LadsPalette.TILE_OUTLINE);
                int ty = MenuChrome.textY(g, r.y(), r.height());
                g.drawText(tab, r.x() + 8, ty, selected ? MenuChrome.TEXT : mix(MenuChrome.MUTED, MenuChrome.TEXT, hover * .7f));
                String count = String.valueOf(s.tabCount(tab));
                g.drawText(count, r.x() + r.width() - 8 - g.textWidth(count), ty, LadsPalette.MENU_DIM_TEXT);
                s.add(id, tab + ", " + count, r, () -> s.selectTab(tab), true);
            }
            MenuChrome.textButton(s, g, "hud", "Move HUD", "expand", px + 16, py + ph - 48, 16, s::moveHud, mx, my, false);
            MenuChrome.textButton(s, g, "more", "More", "menu-dots", px + 16, py + ph - 28, 16, s::openMore, mx, my, s.isMoreOpen());
            cx = px + RAIL + 14; cw = px + pw - 14 - cx;
            // Title at twice the size, "N on" after it, search and the close chip on the right.
            int searchW = 150, closeX = px + pw - 14 - 18, searchX = closeX - 6 - searchW;
            String title = s.searching() ? "Search" : s.favoritesOnly() ? "Favorites" : s.tab();
            int titleRoom = searchX - 8 - cx, titleW = g.textWidth(title) * 2;
            if (titleW <= titleRoom) {
                g.pushPose(); g.translate(cx, py + 16); g.scale(2, 2); g.drawText(title, 0, 0, MenuChrome.TEXT); g.popPose();
                String on = MenuChrome.onCount(s, lines) + " on";
                if (titleW + 6 + g.textWidth(on) <= titleRoom) g.drawText(on, cx + titleW + 6, py + 25, LadsPalette.MENU_DIM_TEXT);
            } else g.drawText(fit(g, title, titleRoom), cx, py + 20, MenuChrome.TEXT);
            MenuChrome.search(s, g, searchX, py + 14, searchW, 20, LadsPalette.MENU_ROW_HOVER, mx, my);
            MenuChrome.close(s, g, closeX, py + 15, 18, mx, my);
            rowsY = py + 44; rowsBottom = py + ph - 8;
        } else {
            // Small windows: the rail becomes a tab row under the header, Move HUD and More go to the bottom.
            cx = px + 10; cw = pw - 20;
            int closeX = px + pw - 10 - 18, searchW = Math.min(150, closeX - 6 - cx), searchX = closeX - 6 - searchW;
            if (searchX >= cx + MenuChrome.logoWidth(g) + 8) MenuChrome.logo(g, cx, py + 8, 18);
            else { searchX = cx; searchW = closeX - 6 - cx; }
            MenuChrome.search(s, g, searchX, py + 8, searchW, 18, LadsPalette.MENU_ROW_HOVER, mx, my);
            MenuChrome.close(s, g, closeX, py + 8, 18, mx, my);
            int tabsY = py + 34;
            rowsY = tabsY + MenuChrome.tabs(s, g, cx, tabsY, cw, mx, my) + 4;
            int footY = py + ph - 22;
            int moreX = cx + cw - MenuChrome.buttonWidth(g, "More") + 2, hudX = moreX - 10 - MenuChrome.buttonWidth(g, "Move HUD");
            MenuChrome.textButton(s, g, "hud", "Move HUD", "expand", hudX, footY, 16, s::moveHud, mx, my, false);
            MenuChrome.textButton(s, g, "more", "More", "menu-dots", moreX, footY, 16, s::openMore, mx, my, s.isMoreOpen());
            if (!s.notice().isEmpty()) g.drawText(fit(g, s.notice(), hudX - 8 - cx), cx, MenuChrome.textY(g, footY, 16), MenuChrome.TEXT);
            rowsBottom = footY - 4;
        }
        if (rail && !s.notice().isEmpty()) g.drawText(fit(g, s.notice(), cw), cx, py + ph - 12, MenuChrome.TEXT);
        if (rail && !s.notice().isEmpty()) rowsBottom -= 12;
        LadsSettingsScreen.Rect vp = new LadsSettingsScreen.Rect(cx - 6, rowsY, cw + 12, Math.max(ROW, rowsBottom - rowsY));
        s.viewport(vp);
        int total = 0;
        for (LadsSettingsScreen.Line line : lines) total += height(line);
        s.contentHeight(total);
        int rowW = cw + 12 - (s.scrollable() ? 8 : 0), y = rowsY - s.scroll();
        g.enableScissor(vp.x(), vp.y(), vp.x() + vp.width(), vp.y() + vp.height());
        if (lines.isEmpty()) for (int i = 0; i < s.emptyText().size(); i++) g.drawText(s.emptyText().get(i), cx, rowsY + 6 + i * 12, MenuChrome.MUTED);
        for (LadsSettingsScreen.Line line : lines) {
            int h = height(line);
            if (y + h > vp.y() && y < vp.y() + vp.height()) {
                if (line instanceof LadsSettingsScreen.Row row) row(s, g, s.entryOf(row), cx, y, rowW, vp, mx, my);
                else if (line instanceof LadsSettingsScreen.Hit hit) s.hitRow(g, hit, cx - 6, y, rowW, 20, mx, my);
                else if (line instanceof LadsSettingsScreen.Heading t) g.drawText(t.text(), cx, y + 6, MenuChrome.MUTED);
                else if (line instanceof LadsSettingsScreen.Hint t) g.drawText(fit(g, t.text(), cw), cx, y + 6, MenuChrome.TEXT);
            }
            y += h;
        }
        g.disableScissor();
        s.drawScrollbar(g);
    }

    private static int height(LadsSettingsScreen.Line line) { return line instanceof LadsSettingsScreen.Row ? ROW : line instanceof LadsSettingsScreen.Hit ? 22 : 18; }

    private static void row(LadsSettingsScreen s, LadsGraphics g, LadsSettingsScreen.Entry e, int cx, int y, int rowW, LadsSettingsScreen.Rect vp, int mx, int my) {
        String rowId = "detail:" + e.key(), swId = "card:" + e.key();
        LadsSettingsScreen.Rect row = new LadsSettingsScreen.Rect(cx - 6, y, rowW, ROW);
        int swX = row.x() + row.width() - 6 - 20;
        LadsSettingsScreen.Rect sw = new LadsSettingsScreen.Rect(swX - 4, y, 28, ROW);
        boolean inView = vp.contains(mx, my), onSwitch = sw.contains(mx, my) && inView, onRow = row.contains(mx, my) && inView;
        float hover = s.hover(rowId, onRow && !onSwitch || s.focused(rowId));
        if (hover > .01f) round(g, row.x(), row.y(), row.width(), row.height(), mix(LadsPalette.MENU_PANEL, LadsPalette.MENU_ROW_HOVER, hover), 5);
        if (s.focused(rowId)) MenuChrome.outline(g, row.x(), row.y(), row.width(), row.height(), LadsPalette.TILE_OUTLINE);
        if (s.focused(swId)) MenuChrome.outline(g, swX - 3, y + 2, 26, ROW - 4, LadsPalette.TILE_OUTLINE);
        int ty = MenuChrome.textY(g, y, ROW);
        MenuChrome.moduleIcon(g, e.icon(), cx, y + (ROW - 12) / 2, 12, e.blocked() ? MenuChrome.ACCENT : e.on() ? MenuChrome.TEXT : LadsPalette.MENU_DIM_TEXT);
        int nameX = cx + 20, right = swX - 8;
        // Right side before the switch: a server state in its color, else "Settings >" while hovered.
        if (!e.status().isEmpty()) {
            String status = fit(g, e.status(), Math.max(30, (right - nameX) / 2));
            right -= g.textWidth(status);
            g.drawText(status, right, ty, e.statusColor());
            right -= 8;
        } else if (hover > .01f) {
            String label = "Settings";
            int lw = g.textWidth(label) + 12;
            if (right - lw > nameX + 60) {
                g.drawText(label, right - lw, ty, mix(MenuChrome.MUTED, MenuChrome.TEXT, hover));
                com.thelads.core.client.title.TitleScreenTheme.icon(g, "angle-right", right - 9, y + (ROW - 9) / 2, 9, mix(MenuChrome.MUTED, MenuChrome.TEXT, hover));
                right -= lw + 8;
            }
        }
        boolean wide = right - nameX >= 200;
        int nameW = wide ? 92 : right - nameX;
        // The tooltip repeats the description, so it shows only where the row does not show it whole.
        if (onRow && (!wide || g.textWidth(e.description()) > right - nameX - 101)) s.hoverEntry(e);
        g.drawText(fit(g, e.title(), nameW), nameX, ty, e.blocked() ? MenuChrome.ACCENT : MenuChrome.TEXT);
        if (wide) g.drawText(fit(g, e.description(), right - nameX - 101), nameX + 101, ty, LadsPalette.MENU_DIM_TEXT);
        if (e.settingsOnly()) com.thelads.core.client.title.TitleScreenTheme.icon(g, "angle-right", swX + 11, y + (ROW - 9) / 2, 9, MenuChrome.MUTED);
        else MenuChrome.toggleSwitch(g, swX, y + (ROW - 10) / 2, e.on(), e.blocked());
        // The switch first: a click on it switches, anywhere else on the row opens settings.
        s.add(swId, e.narration(), sw, e.toggle(), e.settings());
        s.add(rowId, "Settings for " + e.title(), row, e.settings(), true);
    }
}
