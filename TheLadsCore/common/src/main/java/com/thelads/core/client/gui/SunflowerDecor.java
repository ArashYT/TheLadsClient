package com.thelads.core.client.gui;

import com.thelads.core.client.bridge.LadsGraphics;

/** The Sunflower MC pack's small menu decorations; nothing is drawn outside it. */
public final class SunflowerDecor {
    private SunflowerDecor() {}

    /** A sunflower head, {@code size} px square. */
    public static void corner(LadsGraphics g, int x, int y, int size) {
        if (LadsPalette.PACK) g.drawSprite("theladscore:gui/sunflower", x, y, size);
    }

    /** A tiny purple heart. */
    public static void heart(LadsGraphics g, int x, int y, int size) {
        if (LadsPalette.PACK) g.drawSprite("theladscore:gui/sunflower_heart", x, y, size);
    }
}
