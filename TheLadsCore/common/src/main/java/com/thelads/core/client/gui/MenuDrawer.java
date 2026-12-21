package com.thelads.core.client.gui;

import com.thelads.core.client.bridge.LadsGraphics;
import com.thelads.core.client.hud.HudGroupLayout;
import com.thelads.core.client.title.TitleScreenTheme;
import com.thelads.core.config.*;
import com.thelads.core.config.Module;
import java.util.ArrayList;
import java.util.List;
import static com.thelads.core.client.gui.MenuGraphics.*;

/**
 * Live Drawer layout: a narrow panel on the left edge, the game (and its HUD) running beside it. Tabs fold open one at a time,
 * a module's settings open under its row, and a HUD the game draws on the right can be dragged where it is.
 * Every switch goes through Entry.toggle() (the server checks and the red warning); the option rows reuse the full page's logic.
 */
final class MenuDrawer {
    private MenuDrawer() {}
    private static final int CAT = 22, MOD = 20, OPT = 18, HEAD = 18, HIT = 22;

    /** One drawn line of the scrolling content. */
    private record Item(int kind, int h, String text, Object a, Object b) {}
    private static final int K_CAT = 0, K_MOD = 1, K_OPT = 2, K_ALL = 3, K_BYPASS = 4, K_HEAD = 5, K_HINT = 6, K_HIT = 7;
    /** Reveal key of a whole section (its tab row and the modules under it); a module's reveal key is its own. */
    static final String SECTION = "category:";

    static int width(LadsGraphics g) { return g.getScaledWidth() >= 400 ? 200 : 160; }

    static void render(LadsSettingsScreen s, LadsGraphics g, int mx, int my) {
        int W = g.getScaledWidth(), H = g.getScaledHeight(), dw = Math.min(width(g), W);
        s.drawerRect(new HudGroupLayout.Rect(0, 0, dw, H));
        // The HUD laid under the drawer: outlines on what the pointer is on and on the open module's.
        if (s.hudDragActiveNow()) {
            DraggableHudScreen hud = s.hudOverlay();
            hud.overlayUpdate(g);
            Module open = s.searching() ? null : s.inline();
            hud.overlayRender(g, mx, my, open != null ? open.getName() : null, new HudGroupLayout.Rect(0, 0, dw, H), true);
        }
        g.fill(0, 0, dw, H, LadsPalette.MENU_PANEL);
        g.fill(dw - 1, 0, dw, H, LadsPalette.MENU_LINE);
        // Header: logo, More, close; the search field under them.
        MenuChrome.logo(g, 8, 6, 18);
        int closeX = dw - 8 - 18, moreX = closeX - 4 - 18;
        MenuChrome.close(s, g, closeX, 6, 18, mx, my);
        moreButton(s, g, moreX, 6, 18, mx, my);
        MenuChrome.search(s, g, 8, 30, dw - 17, 18, mx, my);
        // Footer: Move HUD, and the notice above it.
        int footY = H - 22;
        MenuChrome.textButton(s, g, "hud", "Move HUD", "expand", 10, footY, 16, s::moveHud, mx, my, false);
        int bottom = footY - 4;
        if (!s.notice().isEmpty()) {
            // Whole reason, not a cut line: the drawer is narrow.
            int noticeH = MenuGraphics.lines(g, s.notice(), dw - 16, 4).size() * 12;
            MenuGraphics.wrap(g, s.notice(), 8, footY - 2 - noticeH, dw - 16, 4, MenuChrome.TEXT);
            bottom = footY - 4 - noticeH;
        }
        LadsSettingsScreen.Rect vp = new LadsSettingsScreen.Rect(0, 54, dw - 1, Math.max(MOD, bottom - 54));
        s.viewport(vp);

        List<Item> items = items(s);
        int total = 0;
        for (Item it : items) total += it.h();
        s.contentHeight(total + 4);
        int rw = dw - 1 - 12 - (s.scrollable() ? 8 : 0), x = 6, y = vp.y() - s.scroll();
        String reveal = s.revealKey();
        g.enableScissor(vp.x(), vp.y(), vp.x() + vp.width(), vp.y() + vp.height());
        Module owner = s.inline();
        int blockTop = -1;
        for (Item it : items) {
            if (reveal != null && reveals(it, reveal)) blockTop = y;
            if (y + it.h() > vp.y() && y < vp.y() + vp.height()) draw(s, g, it, x, y, rw, vp, mx, my, owner);
            y += it.h();
        }
        g.disableScissor();
        if (blockTop >= 0) {
            int blockH = 0;
            boolean in = false, section = reveal.startsWith(SECTION);
            for (Item it : items) {
                if (in && (section ? it.kind() == K_CAT : it.kind() != K_OPT && it.kind() != K_ALL && it.kind() != K_BYPASS)) break;
                if (reveals(it, reveal)) in = true;
                if (in) blockH += it.h();
            }
            s.scrollIntoView(new LadsSettingsScreen.Rect(x, blockTop, rw, Math.min(blockH, vp.height())));
        }
        s.drawScrollbar(g);
    }

    private static boolean reveals(Item it, String key) {
        return it.kind() == K_MOD ? key.equals(((LadsSettingsScreen.Entry)it.a()).key()) : it.kind() == K_CAT && key.equals(SECTION + it.text());
    }

    private static void moreButton(LadsSettingsScreen s, LadsGraphics g, int x, int y, int size, int mx, int my) {
        LadsSettingsScreen.Rect r = new LadsSettingsScreen.Rect(x, y, size, size);
        boolean open = s.isMoreOpen();
        float hover = s.hover("more", r.contains(mx, my) || s.focused("more"));
        round(g, x, y, size, size, mix(LadsPalette.MENU_FIELD, open ? LadsPalette.MENU_SELECTED : LadsPalette.MENU_LINE, open ? 1 : hover), 5);
        if (s.focused("more")) MenuChrome.outline(g, x - 1, y - 1, size + 2, size + 2, LadsPalette.TILE_OUTLINE);
        TitleScreenTheme.icon(g, "menu-dots", x + (size - 9) / 2, y + (size - 9) / 2, 9, mix(MenuChrome.MUTED, MenuChrome.TEXT, open ? 1 : hover));
        s.add("more", "More", r, s::openMore, true);
    }

    /** The content: with a search or filter flat rows, else the eight tabs with the open one's modules under it. */
    private static List<Item> items(LadsSettingsScreen s) {
        List<Item> out = new ArrayList<>();
        boolean flat = s.searching() || s.favoritesOnly();
        if (flat) addLines(s, out);
        else for (String tab : ModuleGroups.TABS) {
            out.add(new Item(K_CAT, CAT, tab, null, null));
            if (tab.equals(s.tab()) && !s.drawerFolded) addLines(s, out);
        }
        if (flat && out.isEmpty()) for (String t : s.emptyText()) out.add(new Item(K_HINT, HEAD, t, null, null));
        return out;
    }

    private static void addLines(LadsSettingsScreen s, List<Item> out) {
        for (LadsSettingsScreen.Line line : s.menuLines()) {
            if (line instanceof LadsSettingsScreen.Row row) {
                LadsSettingsScreen.Entry e = s.entryOf(row);
                out.add(new Item(K_MOD, MOD, e.title(), e, null));
                if (row.members().size() == 1 && row.members().get(0) == s.inline() && !e.settingsOnly()) addInline(s, out, e);
            } else if (line instanceof LadsSettingsScreen.Hit hit) out.add(new Item(K_HIT, HIT, "", hit, null));
            else if (line instanceof LadsSettingsScreen.Heading t) out.add(new Item(K_HEAD, HEAD, t.text(), null, null));
            else if (line instanceof LadsSettingsScreen.Hint t) out.add(new Item(K_HINT, HEAD, t.text(), null, null));
        }
    }

    private static void addInline(LadsSettingsScreen s, List<Item> out, LadsSettingsScreen.Entry e) {
        if (e.blocked()) out.add(new Item(K_BYPASS, OPT, "Blocked here. Bypass...", e, null));
        for (Option o : s.activeOptions()) out.add(new Item(K_OPT, OPT, o.getName(), o, e));
        out.add(new Item(K_ALL, OPT + 4, "All settings", e, null));
    }

    private static void draw(LadsSettingsScreen s, LadsGraphics g, Item it, int x, int y, int rw, LadsSettingsScreen.Rect vp, int mx, int my, Module owner) {
        switch (it.kind()) {
            case K_CAT -> category(s, g, it.text(), x, y, rw, vp, mx, my);
            case K_MOD -> module(s, g, (LadsSettingsScreen.Entry)it.a(), x, y, rw, vp, mx, my, owner);
            case K_OPT -> option(s, g, (Option)it.a(), (LadsSettingsScreen.Entry)it.b(), x, y, rw, vp, mx, my);
            case K_ALL -> goRow(s, g, "inline:all", "All settings", x, y, rw, it.h(), vp, mx, my, () -> s.openFull(((LadsSettingsScreen.Entry)it.a()).members().get(0)), true, true);
            case K_BYPASS -> goRow(s, g, "inline:bypass", it.text(), x, y, rw, it.h(), vp, mx, my, ((LadsSettingsScreen.Entry)it.a()).toggle(), true, false);
            case K_HEAD -> g.drawText(fit(g, it.text(), rw), x + 2, y + 6, MenuChrome.MUTED);
            case K_HINT -> g.drawText(fit(g, it.text(), rw), x + 2, y + 6, MenuChrome.TEXT);
            case K_HIT -> s.hitRow(g, (LadsSettingsScreen.Hit)it.a(), x, y, rw, 20, mx, my);
            default -> {}
        }
    }

    /** Registers a control clipped to the viewport: a row half scrolled out takes clicks only on its visible part. */
    private static void register(LadsSettingsScreen s, LadsSettingsScreen.Rect vp, String id, String label, int x, int y, int w, int h, Runnable action, Runnable secondary, boolean enabled) {
        int top = Math.max(y, vp.y()), bot = Math.min(y + h, vp.y() + vp.height());
        if (bot <= top) return;
        LadsSettingsScreen.Rect r = new LadsSettingsScreen.Rect(x, top, w, bot - top);
        if (secondary != null) s.add(id, label, r, action, secondary); else s.add(id, label, r, action, enabled);
    }

    private static void category(LadsSettingsScreen s, LadsGraphics g, String tab, int x, int y, int rw, LadsSettingsScreen.Rect vp, int mx, int my) {
        String id = "category:" + tab;
        boolean open = tab.equals(s.tab()) && !s.drawerFolded && !s.searching();
        boolean on = vp.contains(mx, my) && new LadsSettingsScreen.Rect(x, y, rw, CAT).contains(mx, my);
        float hover = s.hover(id, on || s.focused(id));
        if (open || hover > .01f) round(g, x, y + 1, rw, CAT - 2, mix(LadsPalette.MENU_ROW_HOVER, LadsPalette.MENU_SELECTED, open ? 1 : hover * .6f), 5);
        if (s.focused(id)) MenuChrome.outline(g, x, y + 1, rw, CAT - 2, LadsPalette.TILE_OUTLINE);
        int ty = MenuChrome.textY(g, y, CAT);
        String count = String.valueOf(s.tabCount(tab));
        int chev = x + rw - 18;
        g.drawText(fit(g, tab, chev - 6 - g.textWidth(count) - 6 - (x + 8)), x + 8, ty, open ? MenuChrome.TEXT : mix(MenuChrome.MUTED, MenuChrome.TEXT, hover * .7f));
        g.drawText(count, chev - 4 - g.textWidth(count), ty, LadsPalette.MENU_DIM_TEXT);
        TitleScreenTheme.icon(g, open ? "angle-small-down" : "angle-right", chev + 2, y + (CAT - 9) / 2, 9, open ? MenuChrome.TEXT : MenuChrome.MUTED);
        register(s, vp, id, tab + ", " + count, x, y, rw, CAT, () -> s.foldTab(tab), null, true);
    }

    private static void module(LadsSettingsScreen s, LadsGraphics g, LadsSettingsScreen.Entry e, int x, int y, int rw, LadsSettingsScreen.Rect vp, int mx, int my, Module owner) {
        String rowId = "detail:" + e.key(), swId = "card:" + e.key();
        boolean open = e.members().size() == 1 && e.members().get(0) == owner;
        int swX = x + rw - 6 - 20;
        LadsSettingsScreen.Rect sw = new LadsSettingsScreen.Rect(swX - 4, y, 28, MOD);
        boolean inView = vp.contains(mx, my), onSwitch = sw.contains(mx, my) && inView, onRow = new LadsSettingsScreen.Rect(x, y, rw, MOD).contains(mx, my) && inView;
        float hover = s.hover(rowId, onRow && !onSwitch || s.focused(rowId));
        if (open) round(g, x, y, rw, MOD, LadsPalette.MENU_SELECTED, 5);
        else if (hover > .01f) round(g, x, y, rw, MOD, mix(LadsPalette.MENU_PANEL, LadsPalette.MENU_ROW_HOVER, hover), 5);
        if (s.focused(rowId)) MenuChrome.outline(g, x, y, rw, MOD, LadsPalette.TILE_OUTLINE);
        if (s.focused(swId)) MenuChrome.outline(g, swX - 3, y + 2, 26, MOD - 4, LadsPalette.TILE_OUTLINE);
        MenuChrome.moduleIcon(g, e.icon(), x + 6, y + (MOD - 12) / 2, 12, e.blocked() ? MenuChrome.ACCENT : e.on() ? MenuChrome.TEXT : LadsPalette.MENU_DIM_TEXT);
        int nameX = x + 24, room = swX - 6 - nameX;
        String name = fit(g, e.title(), room);
        if (onRow && !name.equals(e.title())) s.hoverEntry(e);
        g.drawText(name, nameX, MenuChrome.textY(g, y, MOD), e.blocked() ? MenuChrome.ACCENT : MenuChrome.TEXT);
        if (e.settingsOnly()) TitleScreenTheme.icon(g, "angle-right", swX + 11, y + (MOD - 9) / 2, 9, MenuChrome.MUTED);
        else MenuChrome.toggleSwitch(g, swX, y + (MOD - 10) / 2, e.on(), e.blocked());
        // The switch first (it switches); anywhere else on the row opens the settings under it, a bundle or settings-only entry the full page.
        Runnable click = e.members().size() > 1 || e.settingsOnly() ? e.settings() : () -> s.toggleInline(e.members().get(0));
        register(s, vp, swId, e.narration(), sw.x(), y, sw.width(), MOD, e.toggle(), e.settings(), true);
        register(s, vp, rowId, "Settings for " + e.title(), x, y, rw, MOD, click, e.settings(), true);
    }

    /** A row that opens something: label left, ">" right. */
    private static void goRow(LadsSettingsScreen s, LadsGraphics g, String id, String label, int x, int y, int rw, int h, LadsSettingsScreen.Rect vp, int mx, int my, Runnable action, boolean enabled, boolean accent) {
        inlineBg(g, x, y, rw, h);
        boolean on = enabled && vp.contains(mx, my) && new LadsSettingsScreen.Rect(x, y, rw, h).contains(mx, my);
        float hover = s.hover(id, on || s.focused(id));
        if (hover > .01f) round(g, x + 4, y, rw - 8, OPT, mix(LadsPalette.MENU_FIELD, LadsPalette.MENU_SELECTED, hover), 4);
        if (s.focused(id)) MenuChrome.outline(g, x + 4, y, rw - 8, OPT, LadsPalette.TILE_OUTLINE);
        int color = accent ? mix(MenuChrome.MUTED, MenuChrome.TEXT, hover) : MenuChrome.ACCENT;
        g.drawText(fit(g, label, rw - 34), x + 12, MenuChrome.textY(g, y, OPT), color);
        TitleScreenTheme.icon(g, "angle-right", x + rw - 18, y + (OPT - 9) / 2, 9, color);
        register(s, vp, id, label, x, y, rw, OPT, action, null, enabled);
    }

    private static void inlineBg(LadsGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, mix(LadsPalette.MENU_PANEL, LadsPalette.MENU_ROW_HOVER, .7f));
    }

    private static void option(LadsSettingsScreen s, LadsGraphics g, Option o, LadsSettingsScreen.Entry e, int x, int y, int rw, LadsSettingsScreen.Rect vp, int mx, int my) {
        inlineBg(g, x, y, rw, OPT);
        String id = "option:" + o.getName();
        boolean locked = s.optionLocked(o);
        int color = locked ? LadsPalette.MENU_DIM_TEXT : MenuChrome.TEXT;
        int ty = MenuChrome.textY(g, y, OPT), right = x + rw - 8, left = x + 12;
        boolean hovered = vp.contains(mx, my) && new LadsSettingsScreen.Rect(x, y, rw, OPT).contains(mx, my);
        float hover = s.hover(id, hovered || s.focused(id));
        if (s.focused(id) || s.focused(id + ":go")) MenuChrome.outline(g, x + 4, y, rw - 8, OPT, LadsPalette.TILE_OUTLINE);
        else if (hover > .01f && !locked) round(g, x + 4, y, rw - 8, OPT, mix(LadsPalette.MENU_PANEL, LadsPalette.MENU_FIELD, hover * .5f), 4);
        if (o instanceof SliderOption || o instanceof DoubleOption) {
            double min = o instanceof SliderOption sl ? sl.getMin() : ((DoubleOption)o).getMin();
            double max = o instanceof SliderOption sl ? sl.getMax() : ((DoubleOption)o).getMax();
            double val = o instanceof SliderOption sl ? sl.getValue() : ((DoubleOption)o).get();
            String text = o instanceof SliderOption sl ? sl.display() : SliderOption.format(val);
            int trackW = rw >= 150 ? 60 : 46, valW = Math.min(g.textWidth(text), rw >= 150 ? 40 : 32);
            int trackX = right - valW - 4 - trackW;
            g.drawText(fit(g, o.getName(), trackX - 6 - left), left, ty, color);
            g.drawText(fit(g, text, valW), right - valW, ty, locked ? color : MenuChrome.MUTED);
            int fill = (int)((trackW - 8) * (val - min) / Math.max(.001, max - min));
            g.fill(trackX + 4, y + 8, trackX + trackW - 4, y + 10, LadsPalette.BORDER);
            g.fill(trackX + 4, y + 8, trackX + 4 + Math.max(0, fill), y + 10, locked ? LadsPalette.MENU_DIM_TEXT : LadsPalette.ACCENT);
            g.fill(trackX + 3 + Math.max(0, fill), y + 6, trackX + 6 + Math.max(0, fill), y + 12, locked ? color : MenuChrome.TEXT);
            register(s, vp, id, o.getName() + ", " + text, trackX, y, trackW, OPT, () -> {}, null, !locked);
        } else if (o instanceof DropdownOption d) {
            int w = Math.min(rw / 2, Math.max(40, g.textWidth(d.getValue()) + 30));
            int bx = right - w;
            g.drawText(fit(g, o.getName(), bx - 6 - left), left, ty, color);
            round(g, bx, y + 2, w, OPT - 4, LadsPalette.MENU_FIELD, 4);
            g.drawCenteredText(fit(g, "< " + d.getValue() + " >", w - 6), bx + w / 2, ty, color);
            register(s, vp, id, o.getName() + ", " + d.getValue(), bx, y, w, OPT, () -> {}, null, !locked);
        } else if (o instanceof BoolOption b && boolPlain(s, o)) {
            boolean blocked = e.blocked();
            g.drawText(fit(g, o.getName(), right - 24 - 6 - left), left, ty, blocked ? LadsPalette.MENU_DIM_TEXT : color);
            MenuChrome.toggleSwitch(g, right - 20, y + (OPT - 10) / 2, b.get(), false);
            // ANTI-BAN: a blocked module's settings stay readable but give no working switch here; the red warning comes from its row.
            register(s, vp, id, o.getName() + (b.get() ? ", On" : ", Off"), right - 24, y, 28, OPT, blocked ? () -> {} : () -> s.inlineToggle(b), null, !locked && !blocked);
        } else if (o instanceof ColorOption c) {
            g.drawText(fit(g, o.getName(), right - 20 - 6 - left), left, ty, color);
            round(g, right - 20, y + 4, 20, 10, LadsPalette.TILE_OUTLINE, 3);
            g.fill(right - 19, y + 5, right - 1, y + 13, c.getColor() | 0xFF000000);
            register(s, vp, id, o.getName(), right - 24, y, 28, OPT, () -> s.inlineColor(c, o), null, !locked);
        } else {
            // Profiles, text, lists, sounds, multi-part editors and gated switches: the full page has the room.
            g.drawText(fit(g, o.getName(), rw - 36), left, ty, color);
            TitleScreenTheme.icon(g, "angle-right", x + rw - 18, y + (OPT - 9) / 2, 9, MenuChrome.MUTED);
            register(s, vp, id + ":go", o.getName() + ", opens settings", x, y, rw, OPT, () -> s.openFull(e.members().get(0)), null, true);
        }
    }

    /** A plain on/off option: not behind a server-rule gate (those go to the full page, which has the bypass warning). */
    private static boolean boolPlain(LadsSettingsScreen s, Option o) { return s.optionGate(o) == null; }
}
