package com.thelads.core.client.gui;

/** Lads chrome colors; primary states match TheLadsLauncher/MainWindow.axaml. */
public final class LadsPalette {
    // PackProfile.active() spelled out: forge_earlywindow compiles a copy of this file without the Core.
    private static final boolean PACK = "arash-ryleigh".equals(System.getProperty("lads.packProfile"));
    public static final int BACKGROUND = 0xFF070709;
    public static final int PANEL = 0xFF130B10;
    public static final int CARD = 0xFF1B1015;
    public static final int BORDER = 0xFF44202A;
    public static final int HOVER = 0xFF30161E;
    public static final int PRIMARY = PACK ? 0xFF7A5CC2 : 0xFF8B0000;
    public static final int PRIMARY_HOVER = PACK ? 0xFFB39FE6 : 0xFFB00000;
    public static final int PRIMARY_PRESSED = PACK ? 0xFF55408F : 0xFF600000;
    public static final int ACCENT = 0xFFFF6666;
    public static final int TEXT = 0xFFFFF1F1;
    public static final int MUTED = 0xFFC1A6AB;
    public static final int DISABLED = 0xFF795A62;
    /** Module cards: on = green, off = red (white text on both); the glow tints the edge, hover fill and halo. */
    /** The modules menu (Tiles and Quiet List). */
    public static final int MENU_DIM = 0xD9080506, MENU_PANEL = 0xFF0D0A0B, MENU_LINE = 0xFF2C2327, MENU_FIELD = 0xFF2A2125,
        MENU_SELECTED = 0xFF2A2125, MENU_ROW_HOVER = 0xFF1F181B, MENU_MUTED = 0xFFA8979C, MENU_DIM_TEXT = 0xFF75666B,
        TILE_ON = 0xFF30262A, TILE_OFF = 0xFF151012, TILE_OUTLINE = 0xFF7D6B71, MENU_ON = 0xFF4CCB75, SWITCH_OFF = 0xFF453A3E, SWITCH_KNOB_OFF = 0xFFB9A9AE;
    public static final int CARD_ON = 0xFF1C5A2E, CARD_ON_GLOW = 0xFF5DF08A, CARD_OFF = 0xFF5E1A21, CARD_OFF_GLOW = ACCENT;
    private LadsPalette() {}
}
