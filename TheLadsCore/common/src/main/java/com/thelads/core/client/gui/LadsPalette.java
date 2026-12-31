package com.thelads.core.client.gui;

/** Lads chrome colors; primary states match TheLadsLauncher/MainWindow.axaml. */
public final class LadsPalette {
    // PackProfile.active() spelled out: forge_earlywindow compiles a copy of this file without the Core.
    public static final boolean PACK = "arash-ryleigh".equals(System.getProperty("lads.packProfile"));
    /** {@code purple} in the Sunflower MC pack, {@code regular} everywhere else. */
    public static int pack(int purple, int regular) { return PACK ? purple : regular; }
    public static final int SUNFLOWER = 0xFFF5B81F;
    public static final int BACKGROUND = 0xFF070709;
    public static final int PANEL = PACK ? 0xFF100B16 : 0xFF130B10;
    public static final int CARD = PACK ? 0xFF17101F : 0xFF1B1015;
    public static final int BORDER = PACK ? 0xFF33224A : 0xFF44202A;
    public static final int HOVER = PACK ? 0xFF251836 : 0xFF30161E;
    public static final int PRIMARY = PACK ? 0xFF7A5CC2 : 0xFF8B0000;
    public static final int PRIMARY_HOVER = PACK ? 0xFFB39FE6 : 0xFFB00000;
    public static final int PRIMARY_PRESSED = PACK ? 0xFF55408F : 0xFF600000;
    public static final int ACCENT = PACK ? 0xFFC79BFF : 0xFFFF6666;
    public static final int TEXT = PACK ? 0xFFF6F1FF : 0xFFFFF1F1;
    public static final int MUTED = PACK ? 0xFFB3A6C4 : 0xFFC1A6AB;
    public static final int DISABLED = PACK ? 0xFF665A7A : 0xFF795A62;
    /** Module cards: on = green, off = red (white text on both); the glow tints the edge, hover fill and halo. */
    /** The modules menu (Tiles and Quiet List). */
    public static final int MENU_DIM = PACK ? 0xD9060508 : 0xD9080506, MENU_PANEL = PACK ? 0xFF0B0A0E : 0xFF0D0A0B, MENU_LINE = PACK ? 0xFF27232F : 0xFF2C2327, MENU_FIELD = PACK ? 0xFF25212D : 0xFF2A2125,
        MENU_SELECTED = PACK ? 0xFF25212D : 0xFF2A2125, MENU_ROW_HOVER = PACK ? 0xFF1B1821 : 0xFF1F181B, MENU_MUTED = PACK ? 0xFF9F97AC : 0xFFA8979C, MENU_DIM_TEXT = PACK ? 0xFF6C6678 : 0xFF75666B,
        TILE_ON = PACK ? 0xFF2A2633 : 0xFF30262A, TILE_OFF = PACK ? 0xFF121016 : 0xFF151012, TILE_OUTLINE = PACK ? 0xFF736B80 : 0xFF7D6B71, MENU_ON = 0xFF4CCB75, SWITCH_OFF = PACK ? 0xFF3E3A47 : 0xFF453A3E, SWITCH_KNOB_OFF = PACK ? 0xFFAFA9BC : 0xFFB9A9AE;
    public static final int CARD_ON = 0xFF1C5A2E, CARD_ON_GLOW = 0xFF5DF08A, CARD_OFF = PACK ? 0xFF3A2A55 : 0xFF5E1A21, CARD_OFF_GLOW = ACCENT;
    private LadsPalette() {}
}
