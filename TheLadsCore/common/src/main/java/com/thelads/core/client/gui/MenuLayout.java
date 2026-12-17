package com.thelads.core.client.gui;

import java.util.List;
import java.util.Locale;

/** How the modules menu lays out its modules: a grid of tiles (default), a quiet list, or the live drawer. Saved as "menuLayout". */
public enum MenuLayout {
    TILES("Tiles"), LIST("Quiet List"), DRAWER("Live Drawer");

    /** The layouts the More menu offers. The live drawer joins once it is built; until then a saved "drawer" opens Tiles. */
    public static final List<MenuLayout> OFFERED = List.of(TILES, LIST);
    private static volatile MenuLayout current = TILES;
    private final String label;

    MenuLayout(String label) { this.label = label; }

    public String label() { return label; }
    /** The saved value ("tiles", "list"). */
    public String key() { return name().toLowerCase(Locale.ROOT); }

    public static MenuLayout current() { return current; }
    public static void set(MenuLayout layout) { current = layout != null && OFFERED.contains(layout) ? layout : TILES; }

    /** A saved value back to a layout: missing, unknown and not yet offered values open Tiles. */
    public static MenuLayout parse(String saved) {
        if (saved == null) return TILES;
        for (MenuLayout layout : OFFERED) if (layout.key().equalsIgnoreCase(saved.trim())) return layout;
        return TILES;
    }
}
