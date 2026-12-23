package com.thelads.core.client.gui;

import com.thelads.core.client.bridge.LadsGraphics;
import com.thelads.core.config.HudSettings;
import java.util.ArrayList;
import java.util.List;
import static com.thelads.core.client.gui.MenuGraphics.*;

/** More: one popup for every layout. It holds the layout switch and everything the old header and side bar had. */
final class MoreMenu {
    private MoreMenu() {}
    private record Item(String id, String label, boolean selected, boolean enabled, Runnable action) {}
    private record Group(String title, List<Item> items) {}

    static void render(LadsSettingsScreen s, LadsGraphics g, int mx, int my) {
        int W = g.getScaledWidth(), H = g.getScaledHeight();
        g.fill(0, 0, W, H, 0x99000000);
        List<Group> groups = groups(s, g);
        int pw = Math.min(380, W - 16), cols = pw < 300 ? 2 : 3, pad = 10;
        int ih = H < 300 ? 16 : 18, gap = 4, titleH = 13;
        int ph = height(groups, cols, ih, gap, titleH, pad);
        if (ph > H - 16) { ih = 14; gap = 2; titleH = 11; ph = height(groups, cols, ih, gap, titleH, pad); }
        int px = (W - pw) / 2, py = Math.max(4, (H - ph) / 2);
        round(g, px, py, pw, ph, LadsPalette.TILE_OUTLINE, 6);
        round(g, px + 1, py + 1, pw - 2, ph - 2, LadsPalette.MENU_PANEL, 6);
        int iw = (pw - 2 * pad - (cols - 1) * gap) / cols, y = py + pad;
        for (Group group : groups) {
            g.drawText(group.title(), px + pad, y + 1, MenuChrome.MUTED);
            y += titleH;
            for (int i = 0; i < group.items().size(); i++) {
                Item item = group.items().get(i);
                LadsSettingsScreen.Rect r = new LadsSettingsScreen.Rect(px + pad + (i % cols) * (iw + gap), y + (i / cols) * (ih + gap), iw, ih);
                float hover = s.hover(item.id(), item.enabled() && (r.contains(mx, my) || s.focused(item.id())));
                int bg = item.selected() ? LadsPalette.MENU_SELECTED : LadsPalette.TILE_OFF;
                round(g, r.x(), r.y(), r.width(), r.height(), mix(bg, LadsPalette.MENU_LINE, hover), 4);
                if (s.focused(item.id())) MenuChrome.outline(g, r.x() - 1, r.y() - 1, r.width() + 2, r.height() + 2, LadsPalette.TILE_OUTLINE);
                int color = !item.enabled() ? LadsPalette.MENU_DIM_TEXT : item.selected() ? MenuChrome.TEXT : mix(MenuChrome.MUTED, MenuChrome.TEXT, hover);
                int ty = MenuChrome.textY(g, r.y(), r.height());
                if (item.selected()) {
                    MenuChrome.dot(g, r.x() + 6, r.y() + (r.height() - 5) / 2, LadsPalette.MENU_ON);
                    g.drawText(fit(g, item.label(), r.width() - 18), r.x() + 15, ty, color);
                } else g.drawCenteredText(fit(g, item.label(), r.width() - 8), r.x() + r.width() / 2, ty, color);
                s.add(item.id(), item.label(), r, item.action(), item.enabled());
            }
            y += rows(group, cols) * (ih + gap) + 3;
        }
        // The Flaticon licence asks for this credit where the icons show.
        g.drawText(fit(g, LadsSettingsScreen.iconCredit(), pw - 2 * pad), px + pad, py + ph - pad - g.fontHeight() + 1, LadsPalette.MENU_DIM_TEXT);
        // A click on the panel between items does nothing; a click outside closes More.
        LadsSettingsScreen.Rect panel = new LadsSettingsScreen.Rect(px, py, pw, ph);
        s.add("more-panel", "More", panel, () -> {}, true);
        s.add("more-close", "Close More", new LadsSettingsScreen.Rect(0, 0, W, H), s::closeMore, true);
    }

    private static int rows(Group group, int cols) { return (group.items().size() + cols - 1) / cols; }

    private static int height(List<Group> groups, int cols, int ih, int gap, int titleH, int pad) {
        int h = pad;
        for (Group group : groups) h += titleH + rows(group, cols) * (ih + gap) + 3;
        return h + 12 + pad;
    }

    private static List<Group> groups(LadsSettingsScreen s, LadsGraphics g) {
        List<Group> groups = new ArrayList<>();
        List<Item> layout = new ArrayList<>();
        for (MenuLayout l : MenuLayout.OFFERED)
            layout.add(new Item("layout:" + l.key(), l.label(), MenuLayout.current() == l, true, () -> s.moreLayout(l)));
        groups.add(new Group("Layout", layout));
        HudSettings hud = HudSettings.getInstance();
        int chosen = hud.getHudScale(), vanilla = g.guiScale();
        String fps = "HUD FPS: " + (hud.isHudFpsCapEnabled() ? HudSettings.formatFpsLimit(hud.getHudFpsLimit()).replace(" (Recommended)", "") : "Off");
        boolean locked = com.thelads.core.config.PackProfile.active();
        String scale = locked ? com.thelads.core.config.PackProfile.HUD_LOCKED
            : "HUD scale: " + (chosen == 0 ? "Auto" : String.valueOf(com.thelads.core.client.hud.HudScale.of(g)));
        groups.add(new Group("Look", List.of(
            new Item("global-colors", "Colors", false, true, s::moreColors),
            new Item("global-backgrounds", ColorPicker.backgroundsLabel(), hud.isBackgrounds(), true, ColorPicker::toggleBackgrounds),
            new Item("global-text-shadow", ColorPicker.textShadowLabel(), hud.isTextShadow(), true, ColorPicker::cycleTextShadow),
            new Item("global-hud-fps", fps, hud.isHudFpsCapEnabled(), true, s::moreHudFps),
            new Item("cat-hud-scale", scale, chosen != 0, vanilla > 0 && !locked, () -> s.moreHudScale(vanilla)))));
        List<Item> open = new ArrayList<>(List.of(
            new Item("installed-mods", "Installed mods", false, true, s::moreMods),
            new Item("packs", "Resource packs", false, true, s::morePacks),
            new Item("video", "Video settings", false, true, s::moreVideo)));
        if (com.thelads.core.client.LadsNetwork.titleButton()) open.add(new Item("lads-network", "Lads Network", false, true, s::moreNetwork));
        open.add(new Item("client-import", locked ? "Import: off in pack" : "Import from client", false, !locked, s::moreImport));
        groups.add(new Group("Open", open));
        groups.add(new Group("Show", List.of(
            new Item("show-all", "All modules", ModuleGroups.ALL.equals(s.tab()) && !s.favoritesOnly(), true, s::moreAll),
            new Item("favorites", "Favorites", s.favoritesOnly(), true, s::moreFavorites))));
        return groups;
    }
}
