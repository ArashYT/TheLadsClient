package com.thelads.core.client.gui;

import com.thelads.core.client.bridge.LadsGraphics;
import java.util.ArrayList;
import java.util.List;
import static com.thelads.core.client.gui.MenuGraphics.*;

/** Tiles layout (the default): tabs over a grid of icon tiles. Click switches a module on or off, right-click opens its settings. */
final class MenuTiles {
    private MenuTiles() {}
    private static final int GAP = 6, COLS = 7, TILE = 78;
    private record Placed(LadsSettingsScreen.Line line, int x, int y, int w, int h) {}

    static void render(LadsSettingsScreen s, LadsGraphics g, int mx, int my) {
        int W = g.getScaledWidth(), H = g.getScaledHeight();
        boolean tall = H >= 330;
        int side = W >= 560 ? 29 : W >= 400 ? 16 : 8, top = tall ? 20 : 8;
        int x = side, w = W - 2 * side;
        // Header: logo left, search and the close chip right.
        int closeS = tall ? 20 : 18, searchW = Math.min(160, w - closeS - 6);
        int searchX = x + w - closeS - 6 - searchW;
        if (searchX >= x + MenuChrome.logoWidth(g) + 10) MenuChrome.logo(g, x, top, closeS);
        else { searchW = w - closeS - 6; searchX = x; }
        MenuChrome.search(s, g, searchX, top, searchW, closeS, mx, my);
        MenuChrome.close(s, g, x + w - closeS, top, closeS, mx, my);
        int tabsY = top + closeS + (tall ? 16 : 10);
        int gridY = tabsY + MenuChrome.tabs(s, g, x, tabsY, w, mx, my) + (tall ? 15 : 6);
        int footH = 16, footY = H - (tall ? 28 : 20);
        // The scrollbar sits in the side margin when there is one, so the grid keeps its full width.
        int sbRoom = side >= 16 ? 0 : 8;
        LadsSettingsScreen.Rect vp = new LadsSettingsScreen.Rect(x, gridY, w + (side >= 16 ? Math.min(side - 4, 12) : 0), Math.max(20, footY - 6 - gridY));
        s.viewport(vp);
        int gw = w - sbRoom, cols = Math.max(2, Math.min(COLS, (gw + GAP) / (TILE + GAP)));
        int tw = (gw - (cols - 1) * GAP) / cols, th = tall ? 70 : 56;
        // Lay out in content space: tiles flow in the grid, headings, hints and setting hits take a full line.
        List<LadsSettingsScreen.Line> lines = s.menuLines();
        List<Placed> placed = new ArrayList<>();
        int cy = 0, col = 0;
        for (LadsSettingsScreen.Line line : lines) {
            if (line instanceof LadsSettingsScreen.Row) {
                placed.add(new Placed(line, x + col * (tw + GAP), cy, tw, th));
                if (++col == cols) { col = 0; cy += th + GAP; }
                continue;
            }
            if (col > 0) { col = 0; cy += th + GAP; }
            int lh = line instanceof LadsSettingsScreen.Hit ? 20 : 16;
            placed.add(new Placed(line, x, cy, gw, lh));
            cy += lh + (line instanceof LadsSettingsScreen.Hit ? 3 : 2);
        }
        if (col > 0) cy += th + GAP;
        s.contentHeight(Math.max(0, cy - GAP));
        int off = gridY - s.scroll();
        g.enableScissor(vp.x(), vp.y(), vp.x() + vp.width(), vp.y() + vp.height());
        if (lines.isEmpty()) for (int i = 0; i < s.emptyText().size(); i++) g.drawText(s.emptyText().get(i), x, gridY + 4 + i * 12, MenuChrome.MUTED);
        for (Placed p : placed) {
            int py = p.y() + off;
            if (py + p.h() <= vp.y() || py >= vp.y() + vp.height()) continue;
            if (p.line() instanceof LadsSettingsScreen.Row row) tile(s, g, s.entryOf(row), new LadsSettingsScreen.Rect(p.x(), py, p.w(), p.h()), vp, mx, my);
            else if (p.line() instanceof LadsSettingsScreen.Hit hit) s.hitRow(g, hit, p.x(), py, p.w(), p.h(), mx, my);
            else if (p.line() instanceof LadsSettingsScreen.Heading h) g.drawText(h.text(), p.x(), py + 5, MenuChrome.MUTED);
            else if (p.line() instanceof LadsSettingsScreen.Hint h) g.drawText(fit(g, h.text(), p.w()), p.x(), py + 5, MenuChrome.TEXT);
        }
        g.disableScissor();
        s.drawScrollbar(g);
        // Footer: what the clicks do (or the latest notice) left, Move HUD and More right.
        int moreX = x + w - MenuChrome.buttonWidth(g, "More") + 2, hudX = moreX - 12 - MenuChrome.buttonWidth(g, "Move HUD");
        int hintW = hudX - 10 - x, ty = MenuChrome.textY(g, footY, footH);
        String notice = s.notice();
        if (!notice.isEmpty()) g.drawText(fit(g, notice, hintW), x, ty, MenuChrome.TEXT);
        else {
            String a = "Click: on or off", b = "Right-click: settings";
            int aw = g.textWidth(a), bw = g.textWidth(b);
            if (aw + 18 + bw <= hintW) { g.drawText(a, x, ty, MenuChrome.MUTED); g.drawText(b, x + aw + 18, ty, MenuChrome.MUTED); }
            else if (bw <= hintW) g.drawText(b, x, ty, MenuChrome.MUTED);
        }
        MenuChrome.textButton(s, g, "hud", "Move HUD", "expand", hudX, footY, footH, s::moveHud, mx, my, false);
        MenuChrome.textButton(s, g, "more", "More", "menu-dots", moreX, footY, footH, s::openMore, mx, my, s.isMoreOpen());
    }

    private static void tile(LadsSettingsScreen s, LadsGraphics g, LadsSettingsScreen.Entry e, LadsSettingsScreen.Rect r, LadsSettingsScreen.Rect vp, int mx, int my) {
        String id = "card:" + e.key();
        boolean hot = r.contains(mx, my) && vp.contains(mx, my);
        if (hot) s.hoverEntry(e);
        float hover = s.hover(id, hot || s.focused(id));
        int bg = e.on() ? LadsPalette.TILE_ON : LadsPalette.TILE_OFF;
        if (hover > .01f) {
            round(g, r.x(), r.y(), r.width(), r.height(), mix(bg, LadsPalette.TILE_OUTLINE, hover), 5);
            round(g, r.x() + 1, r.y() + 1, r.width() - 2, r.height() - 2, bg, 5);
        } else round(g, r.x(), r.y(), r.width(), r.height(), bg, 5);
        int fh = g.fontHeight(), icon = r.height() >= 64 ? 24 : 18, gap = r.height() >= 64 ? 10 : 6;
        int pad = (r.height() - icon - gap - fh) / 2;
        int iconColor = e.blocked() ? 0xFF9C4A4F : e.on() ? MenuChrome.TEXT : LadsPalette.MENU_DIM_TEXT;
        MenuChrome.moduleIcon(g, e.icon(), r.x() + (r.width() - icon) / 2, r.y() + pad, icon, iconColor);
        int nameColor = e.blocked() ? MenuChrome.ACCENT : e.on() ? MenuChrome.TEXT : MenuChrome.MUTED;
        g.drawCenteredText(fit(g, e.title(), r.width() - 6), r.x() + r.width() / 2, r.y() + pad + icon + gap, nameColor);
        // Corner mark: green dot = on, red cross = a server rule keeps it off, arrow = settings only.
        if (e.blocked()) com.thelads.core.client.title.TitleScreenTheme.icon(g, "cross-small", r.x() + r.width() - 13, r.y() + 4, 9, MenuChrome.ACCENT);
        else if (e.on()) MenuChrome.dot(g, r.x() + r.width() - 11, r.y() + 6, LadsPalette.MENU_ON);
        else if (e.settingsOnly()) com.thelads.core.client.title.TitleScreenTheme.icon(g, "angle-right", r.x() + r.width() - 13, r.y() + 4, 9, MenuChrome.MUTED);
        s.add(id, e.narration(), r, e.toggle(), e.settings());
    }
}
