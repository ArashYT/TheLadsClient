package com.thelads.core.client.title;

import com.thelads.core.client.gui.SunflowerDecor;
import com.thelads.core.client.bridge.IconAtlas;
import com.thelads.core.client.bridge.LadsGraphics;
import com.thelads.core.client.gui.LadsPalette;
import com.thelads.core.config.ModuleManager;
import com.thelads.core.config.SliderOption;
import java.util.ArrayList;
import java.util.List;

/** Shared title artwork, texture-free but for the logo. Geometry is prepared once per resize. */
public final class TitleScreenTheme {
    private static final int TEXT = LadsPalette.TEXT;
    private static final int MUTED = LadsPalette.MUTED;
    private static final int ACCENT = LadsPalette.ACCENT;
    private TitleScreenTheme() {}

    public record Rect(int x, int y, int width, int height) {}
    public record Layout(int width, int height, boolean wide, int menuX, int menuY,
                         int menuWidth, List<Rect> buttons, int[] farRidge, int[] nearRidge) {}

    public static Layout layout(int width, int height, int buttonCount) { return layout(width, height, buttonCount, false, -1); }

    public static Layout layout(int width, int height, int buttonCount, boolean bottomRow) { return layout(width, height, buttonCount, bottomRow, -1); }

    public static Layout layout(int width, int height, int buttonCount, int networkIndex) { return layout(width, height, buttonCount, false, networkIndex); }

    public static Layout layout(int width, int height, int buttonCount, boolean bottomRow, int networkIndex) {
        width = Math.max(240, width);
        height = Math.max(180, height);
        buttonCount = Math.max(0, buttonCount);
        boolean wide = width >= 530 && height >= 280;
        int menuWidth = wide ? Math.min(248, width * 43 / 100) : Math.min(300, width - 32);
        int menuX = wide ? width - menuWidth - 28 : (width - menuWidth) / 2;
        int columns = buttonCount > 14 ? 3 : 2;
        int heroCount = Math.min(buttonCount, networkIndex >= 0 ? Math.min(2, networkIndex) : 2);
        boolean hasNetwork = networkIndex >= 0 && networkIndex < buttonCount;
        int beforeNet = hasNetwork ? Math.max(0, networkIndex - heroCount) : Math.max(0, buttonCount - heroCount);
        int afterNet = hasNetwork ? Math.max(0, buttonCount - Math.max(heroCount, networkIndex + 1)) : 0;
        int gap = height < 220 ? 3 : height < 260 ? 5 : 6;
        int available = height - (wide ? 78 : height < 220 ? 71 : 104);
        int smallRows = (hasNetwork ? 1 : 0) + (beforeNet + columns - 1) / columns + (afterNet + columns - 1) / columns;
        int maxColumns = hasNetwork ? 5 : 4;
        while (columns < maxColumns && heroCount * 18 + smallRows * 14 + Math.max(0, heroCount + smallRows - 1) * gap > available) {
            columns++;
            smallRows = (hasNetwork ? 1 : 0) + (beforeNet + columns - 1) / columns + (afterNet + columns - 1) / columns;
        }
        int smallHeight = Math.max(14, Math.min(27, (available - heroCount * 32 - gap * (heroCount + smallRows - 1)) / Math.max(1, smallRows)));
        int heroHeight = Math.max(18, Math.min(36, (available - smallRows * smallHeight - gap * (heroCount + smallRows - 1)) / Math.max(1, heroCount)));
        int menuHeight = heroCount * heroHeight + smallRows * smallHeight + Math.max(0, heroCount + smallRows - 1) * gap;
        int menuY = wide ? (height - menuHeight) / 2 + 4 : height < 220 ? 42 : Math.max(66, (height - menuHeight) / 2 + 14);
        List<Rect> buttons = new ArrayList<>(buttonCount);
        int y = menuY;
        int slot = 0;
        int cellWidth = (menuWidth - (columns - 1) * gap) / columns;
        for (int i = 0; i < buttonCount; i++) {
            if (i < heroCount) {
                buttons.add(new Rect(menuX, y, menuWidth, heroHeight));
                y += heroHeight + gap;
            } else if (i == networkIndex) {
                if (slot % columns != 0) {
                    y += smallHeight + gap;
                    slot = 0;
                }
                buttons.add(new Rect(menuX, y, menuWidth, smallHeight));
                y += smallHeight + gap;
            } else {
                int remainingBeforeBreak = hasNetwork && i < networkIndex ? networkIndex - i : buttonCount - i;
                int col = slot % columns;
                // The last odd action spans the row, keeping every native control reachable.
                boolean aloneInRow = col == 0 && remainingBeforeBreak == 1;
                int cellActualWidth = aloneInRow ? menuWidth : cellWidth;
                buttons.add(new Rect(menuX + col * (cellWidth + gap), y, cellActualWidth, smallHeight));
                slot++;
                if (col + 1 == columns || aloneInRow) {
                    y += smallHeight + gap;
                    slot = 0;
                }
            }
        }
        int[][] ridges = computeRidges(height);
        return new Layout(width, height, wide, menuX, menuY, menuWidth, List.copyOf(buttons), ridges[0], ridges[1]);
    }

    static int[][] computeRidges(int height) {
        int samples = 96;
        int[] far = new int[samples + 1], near = new int[samples + 1];
        for (int i = 0; i <= samples; i++) {
            double x = (double) i / samples;
            far[i] = (int)(height * (.56 + .10 * Math.sin(x * 13 + .8) + .045 * Math.cos(x * 31)));
            near[i] = (int)(height * (.74 + .08 * Math.sin(x * 11 + 2.1) + .035 * Math.cos(x * 43)));
        }
        return new int[][] {far, near};
    }

    public static void renderBackground(LadsGraphics g, Layout l, String username,
                                        String version, boolean online, double seconds) {
        renderBackground(g, l, username, version, online, seconds, false);
    }

    /** The account card's account-switcher button. */
    public static final String SWITCH = "Switch";
    public static final String PAUSE_SWITCH = "Switch Account";

    /** The two-line Blockbench logo for TitleNoir (docs/art/logo), the pre-1.13.3 one-line logo for the legacy layout, and the line under it. */
    public static final String LOGO = com.thelads.core.config.PackProfile.active() ? "/assets/theladscore/logo/lads_client_2line_sunflower.png" : "/assets/theladscore/logo/lads_client_2line.png",
        LEGACY_LOGO = com.thelads.core.config.PackProfile.active() ? LOGO : "/assets/theladscore/logo/lads_client_1line.png", // the pack has no red one-line logo
        TAGLINE = com.thelads.core.config.PackProfile.active() ? "For Arash & his puppy" : "Built for the lads.";
    private static final int LOGO_WIDTH = 934, LOGO_HEIGHT = 584;
    private static final int LEGACY_LOGO_WIDTH = com.thelads.core.config.PackProfile.active() ? LOGO_WIDTH : 2006, LEGACY_LOGO_HEIGHT = com.thelads.core.config.PackProfile.active() ? LOGO_HEIGHT : 320;
    static int logoWidth(int maxWidth, int maxHeight) { return Math.max(1, Math.min(maxWidth, maxHeight * LOGO_WIDTH / LOGO_HEIGHT)); }
    static int logoHeight(int width) { return Math.max(1, width * LOGO_HEIGHT / LOGO_WIDTH); }
    static int legacyLogoWidth(int maxWidth, int maxHeight) { return Math.max(1, Math.min(maxWidth, maxHeight * LEGACY_LOGO_WIDTH / LEGACY_LOGO_HEIGHT)); }
    static int legacyLogoHeight(int width) { return Math.max(1, width * LEGACY_LOGO_HEIGHT / LEGACY_LOGO_WIDTH); }

    /**
     * {@code withSwitch}: the account card keeps room after the name for its Switch button, whose place this returns (null
     * without it): labelled, or its icon alone when the bottom line is too narrow for the label.
     */
    static void renderBackdropScene(LadsGraphics g, int w, int h, boolean wide, int[] farRidge, int[] nearRidge, double seconds) {
        for (int i = 0; i < 32; i++) {
            int top = i * h / 32, bottom = (i + 1) * h / 32;
            g.fill(0, top, w, bottom, mix(LadsPalette.BACKGROUND, LadsPalette.pack(0xFF1F1333, 0xFF30111C), i / 31f));
        }
        // A restrained moving light ribbon: 20 translucent quads, no shaders or textures.
        int glowX = wide ? w / 3 : w * 3 / 4;
        for (int i = 0; i < 20; i++) {
            int x = glowX - w / 4 + i * w / 38;
            int y = (int)(h * .22 + Math.sin(i * .18 + seconds * .12) * h * .045);
            g.fill(x, y, x + Math.max(2, w / 38), y + h / 4,
                alpha(LadsPalette.pack(0x008C5CD6, 0x00C73A48), 4 + (int)(10 * Math.sin(Math.PI * i / 20))));
        }
        for (int i = 0; i < 24; i++) {
            int x = (i * 137 + 31) % w;
            int y = 15 + (i * 47 + 9) % Math.max(20, h / 3);
            int strength = 60 + (int)(28 * (1 + Math.sin(seconds * .35 + i)));
            g.fill(x, y, x + 1, y + 1, alpha(LadsPalette.TEXT & 0xFFFFFF, strength));
        }
        int moonX = wide ? w / 3 : w * 4 / 5, moonY = h / 5;
        disk(g, moonX, moonY, Math.max(13, h / 17), LadsPalette.pack(0x14C79BFF, 0x14FF6666));
        disk(g, moonX, moonY, Math.max(10, h / 23), LadsPalette.pack(0xFFD8C9ED, 0xFFEDC9C9));
        ridge(g, farRidge, w, h, LadsPalette.pack(0xFF170F24, 0xFF200C15));
        ridge(g, nearRidge, w, h, LadsPalette.pack(0xFF0C0812, 0xFF10080C));
        for (int y = h * 4 / 5; y < h; y += Math.max(1, h / 30))
            g.fill(0, y, w, Math.min(h, y + Math.max(1, h / 30)), alpha(LadsPalette.pack(0x00030007, 0x00070005), Math.min(160, (y - h * 4 / 5) * 400 / h)));
    }

    public static Rect renderBackground(LadsGraphics g, Layout l, String username,
                                        String version, boolean online, double seconds, boolean withSwitch) {
        int w = l.width(), h = l.height();
        renderBackdropScene(g, w, h, l.wide(), l.farRidge(), l.nearRidge(), seconds);

        int brandX = l.wide() ? 32 : l.menuX();
        int brandY = l.wide() ? Math.max(55, h / 2 - 70) : 16;
        if (l.wide()) {
            if (!wideLogo(g, l, brandX)) {
                float brandScale = Math.min(com.thelads.core.modules.TitleScreenModule.logoScale(), Math.min(
                    (l.menuX() - brandX - 28f) / Math.max(1, g.textWidth("LADS") * 4.6f),
                    (h - 48f - brandY) / 125f));
                g.pushPose(); g.translate(brandX, brandY); g.scale(brandScale, brandScale); g.translate(-brandX, -brandY);
                scaledText(g, "THE", brandX, brandY, 2.4f, TEXT);
                scaledText(g, "LADS", brandX - 1, brandY + 27, 4.6f, TEXT);
                g.drawText("C L I E N T", brandX + 2, brandY + 76, ACCENT);
                if (com.thelads.core.config.PackProfile.active()) g.drawText(TAGLINE, brandX + 2, brandY + 101, MUTED);
                g.popPose();
            }
            int panelBottom = l.buttons().isEmpty() ? l.menuY() + 40 : l.buttons().get(l.buttons().size() - 1).y() + l.buttons().get(l.buttons().size() - 1).height();
            roundRect(g, l.menuX() - 12, l.menuY() - 30, l.menuWidth() + 24, panelBottom - l.menuY() + 42, 9, LadsPalette.pack(0xCC100B16, 0xCC130B10));
            g.drawText("LET'S PLAY", l.menuX(), l.menuY() - 18, MUTED);
            g.fill(l.menuX() + l.menuWidth() - 22, l.menuY() - 16, l.menuX() + l.menuWidth(), l.menuY() - 15, ACCENT);
            SunflowerDecor.corner(g, l.menuX() + l.menuWidth() - 12, l.menuY() - 29, 12);
        } else if (!narrowLogo(g, l)) {
            mark(g, brandX, brandY, ACCENT);
            float brandScale = Math.min(2.05f * com.thelads.core.modules.TitleScreenModule.logoScale(), Math.min(
                (l.menuWidth() - 28f) / Math.max(1, g.textWidth("THE LADS")),
                (h < 220 ? 21f : 23f) / g.fontHeight()));
            scaledText(g, "THE LADS", brandX + 27, brandY - 1, brandScale, TEXT);
            if (h >= 220) g.drawText(fit(g, com.thelads.core.config.PackProfile.active() ? "C L I E N T  /  " + TAGLINE.toUpperCase(java.util.Locale.ROOT) : "C L I E N T", l.menuWidth() - 28), brandX + 28, brandY + 23, MUTED);
        }
        g.fill(16, h - 29, w - 16, h - 28, LadsPalette.pack(0x2933224A, 0x2944202A));
        String build = com.thelads.core.LadsVersion.clientName() + " (" + version + ")";
        int room = w - g.textWidth(build) - 58, labelled = g.textWidth(SWITCH) + COMPACT_PADDING;
        int switchWidth = !withSwitch ? 0 : room >= labelled + 66 ? labelled : 16; // the label while the name keeps a few letters
        int right = renderAccount(g, h, username, Math.min(l.wide() ? 170 : 150, room - (withSwitch ? switchWidth + 6 : 0)));
        g.drawText(build, w - 18 - g.textWidth(build), h - 21, MUTED);
        int switchX = Math.max(right, Math.min(right + 6, w - 18 - g.textWidth(build) - switchWidth));
        return withSwitch ? new Rect(switchX, h - 25, switchWidth, 16) : null;
    }

    static final String LOGO_GLOW = com.thelads.core.config.PackProfile.active() ? "/assets/theladscore/logo/lads_client_2line_glow_sunflower.png" : "/assets/theladscore/logo/lads_client_2line_glow.png", LEGACY_LOGO_GLOW = com.thelads.core.config.PackProfile.active() ? LOGO_GLOW : "/assets/theladscore/logo/lads_client_1line_glow.png";
    /** The sheen's nested bands, widest first, as shares of its whole width. */
    private static final double[] GLOW_LAYERS = {1, .7, .45, .25};
    private static final double GLOW_SWEEP = 1.6, GLOW_PERIOD = 5; // seconds: one top-left to bottom-right pass, then the pause

    /**
     * A bright diagonal sheen sweeping across the logo from its top-left to its bottom-right, then a pause. The glow picture holds only the
     * logo's own pixels (low alpha), so the band shows on the letters and nowhere else; it is drawn again in ever narrower bands, which
     * stack up to a bright core with soft edges. Frame-time (nanoTime) based.
     */
    static void logoGlow(LadsGraphics g, String glow, int x, int y, int width, int height) {
        double t = (System.nanoTime() / 1e9) % GLOW_PERIOD / GLOW_SWEEP;
        if (t >= 1 || width < 8 || height < 4) return;
        double eased = t * t * (3 - 2 * t), reach = width + height, band = Math.max(8, reach * .22);
        double centre = -band + (reach + 2 * band) * eased; // the band's x + y position
        int layers = com.thelads.core.config.PackProfile.active() ? 1 : GLOW_LAYERS.length; // the purple glow picture is near opaque: one pass is bright already
        int steps = Math.max(1, Math.min(height, 16)); // horizontal strips follow the diagonal edge: each is clipped to its slice of the band
        for (int i = 0; i < steps; i++) {
            int y0 = y + height * i / steps, y1 = y + height * (i + 1) / steps;
            double mid = (y0 + y1) / 2.0 - y;
            for (int layer = 0; layer < layers; layer++) {
                double half = band / 2 * GLOW_LAYERS[layer];
                int left = Math.max(x, (int) Math.round(x + centre - half - mid)), right = Math.min(x + width, (int) Math.round(x + centre + half - mid));
                if (right <= left) continue;
                g.enableScissor(left, y0, right, y1);
                for (int draw = 0; draw <= layer / 2; draw++) g.drawImage(glow, x, y, width, height);
                g.disableScissor();
            }
        }
    }

    /** The pre-1.13.3 one-line logo left of the legacy layout's menu panel, its width from Logo Scale within the room. False: the version could not draw it (the text artwork instead). */
    private static boolean wideLogo(LadsGraphics g, Layout l, int left) {
        int roomWidth = l.menuX() - 28 - left, top = 30, tag = com.thelads.core.config.PackProfile.active() ? 14 : 0, roomHeight = l.height() - 34 - top; // the panel; the header; the account line
        int width = Math.min(legacyLogoWidth(roomWidth, roomHeight - tag), Math.round(260 * com.thelads.core.modules.TitleScreenModule.logoScale())), height = legacyLogoHeight(width);
        int x = left + (roomWidth - width) / 2, y = top + (roomHeight - height - tag) / 2;
        if (!g.drawImage(LEGACY_LOGO, x, y, width, height)) return false;
        logoGlow(g, LEGACY_LOGO_GLOW, x, y, width, height);
        if (tag > 0) g.drawCenteredText(TAGLINE, x + width / 2, y + height + 5, MUTED);
        TitleSplash.draw(g, x, y, width, height, left, l.menuX() - 4, Integer.MAX_VALUE);
        return true;
    }

    /** Left edge of the title's top-right control row in the legacy layout (Update while there is one, globe, fullscreen). */
    public static int headerLeft(int screenWidth, boolean updateShown) {
        int left = languageX(screenWidth, HEADER_SIZE);
        if (updateShown) left -= HEADER_GAP + HEADER_SIZE;
        return left;
    }

    /** The narrow legacy logo box {x, y, width, height, under, beside}: centred over the menu, and pushed below the control row (never over it) when it would reach it. {@code taglineWidth}: 0 for no tagline. */
    public static int[] narrowLogoBox(int sw, int sh, int menuY, int menuWidth, int taglineWidth, float scale, int toolbarLeft) {
        int top = 4;
        int[] box = null;
        for (int pass = 0; pass < 2; pass++) {
            int room = menuY - 4 - top, logoRoom = taglineWidth > 0 && room >= 36 ? room - 14 : room;
            int width = Math.max(1, Math.round(legacyLogoWidth(menuWidth, logoRoom) * Math.min(1f, scale))), height = legacyLogoHeight(width);
            boolean under = taglineWidth > 0 && room - height >= 14, beside = taglineWidth > 0 && !under && sh >= 220 && width + 8 + taglineWidth <= menuWidth;
            int x = (sw - width - (beside ? 8 + taglineWidth : 0)) / 2, y = top + (room - height - (under ? 14 : 0)) / 2;
            if (pass == 1 && width < 24) break; // no room under the row: keep the first box
            box = new int[] {x, y, width, height, under ? 1 : 0, beside ? 1 : 0};
            if (pass == 1 || x + width <= toolbarLeft - 4 || top > 4) break;
            top = 6 + HEADER_SIZE + 2;
        }
        return box;
    }

    /** The pre-1.13.3 one-line logo over the legacy layout's narrow menu, the tagline under it or, where only a row fits, beside it. False: the version could not draw it. */
    private static boolean narrowLogo(LadsGraphics g, Layout l) {
        int left = headerLeft(l.width(), com.thelads.core.client.LauncherUpdate.available() != null);
        int text = com.thelads.core.config.PackProfile.active() ? g.textWidth(TAGLINE) : 0;
        int[] b = narrowLogoBox(l.width(), l.height(), l.menuY(), l.menuWidth(), text, com.thelads.core.modules.TitleScreenModule.logoScale(), left);
        int x = b[0], y = b[1], width = b[2], height = b[3];
        if (!g.drawImage(LEGACY_LOGO, x, y, width, height)) return false;
        logoGlow(g, LEGACY_LOGO_GLOW, x, y, width, height);
        if (b[4] == 1) g.drawCenteredText(TAGLINE, x + width / 2, y + height + 5, MUTED);
        if (b[5] == 1) g.drawText(TAGLINE, x + width + 8, y + (height - g.fontHeight()) / 2, MUTED);
        else TitleSplash.draw(g, x, y, width, height, 2, l.width() - 2, Integer.MAX_VALUE);
        return true;
    }

    private static int tooltipWidth, tooltipHeight;

    /**
     * A version's title draws in a canvas pose, but its tooltips wait for the game's flush outside that pose, where canvas coordinates land
     * wrongly unless GUI scale and canvas agree. So it flushes them through here, inside the pose with the canvas pointer; meanwhile the graphics
     * report the canvas as the screen (each version's GUI graphics mixin reads these), so tooltips stay on it.
     */
    public static void flushTooltips(int canvasWidth, int canvasHeight, Runnable flush) {
        tooltipWidth = canvasWidth;
        tooltipHeight = canvasHeight;
        try { flush.run(); } finally { tooltipWidth = tooltipHeight = 0; }
    }

    /** The canvas while a title flushes its tooltips, else 0. */
    public static int tooltipWidth() { return tooltipWidth; }
    public static int tooltipHeight() { return tooltipHeight; }

    /** The signed-in account at the bottom left, as on the title screen (the pause menu shows it too); returns its right edge. */
    /** The pause menu's way to the account switcher: left of Fullscreen, as beside the account name it would sit on Save and Quit in a small window. */
    public static Rect pauseSwitch(LadsGraphics g, int fullscreenX) {
        int width = g.textWidth(PAUSE_SWITCH) + COMPACT_PADDING;
        return new Rect(fullscreenX - 6 - width, 6, width, 20);
    }

    public static int renderAccount(LadsGraphics g, int height, String username, int maxWidth) {
        var titleModule = ModuleManager.getInstance().getModule("TitleScreen");
        float accountScale = titleModule != null && titleModule.getOption("Account Card Scale") instanceof SliderOption value
            ? (float)value.getValue() / 100f : 1f;
        String name = fit(g, username == null ? "Player" : username, (int)(maxWidth / accountScale) - 15);
        g.pushPose(); g.translate(18, height - 21); g.scale(accountScale, accountScale);
        g.drawHead(username == null ? "Player" : username, null, 0, 0, 8); g.drawText(name, 15, 0, TEXT); g.popPose();
        return 18 + Math.round((name.isEmpty() ? 9 : 15 + g.textWidth(name)) * accountScale);
    }


    private static final boolean QA_ARROW = System.getenv("LADS_QA_ARROW") != null;
    /** QA only (env LADS_QA_ARROW): one log line per rendered frame with the arrow's eased x offset. */
    static void qaArrow(String layout, float dx) { if (QA_ARROW && dx > 0) System.out.println("Lads QA arrow " + layout + " t=" + (System.nanoTime() / 1000000L) + " dx=" + dx); }
    public static void renderButtonSurface(LadsGraphics g,int x,int y,int width,int height,boolean hovered,boolean focused,boolean active,float opacity) {
        renderButtonSurface(g,x,y,width,height,hovered,focused,active,opacity,0);
    }
    /** {@code lift}: the eased hover of a lifting button (ButtonLift), drawn as its glow. */
    public static void renderButtonSurface(LadsGraphics g,int x,int y,int width,int height,boolean hovered,boolean focused,boolean active,float opacity,float lift) {
        int a=Math.round(Math.max(0,Math.min(1,opacity))*255);
        glow(g,x,y,width,height,5,lift*opacity);
        if(focused&&active)roundRect(g,x-1,y-1,width+2,height+2,5,(ACCENT&0xFFFFFF)|a<<24);
        roundRect(g,x,y+2,width,height,5,(a/3)<<24);
        roundRect(g,x,y,width,height,5,((active?(hovered?LadsPalette.HOVER:LadsPalette.CARD):LadsPalette.PANEL)&0xFFFFFF)|a<<24);
        if(width>10)g.fill(x+5,y,x+width-5,y+1,(LadsPalette.pack(0x00C79BFF, 0x00FF6666))|((hovered?a/2:a/6)<<24));
    }
    public static void renderLogo(LadsGraphics g,int centerX,int top,int height) {
        float scale=Math.max(.5f,height/42f);
        g.pushPose();g.translate(centerX,top);g.scale(scale,scale);
        g.drawCenteredText("THE",0,0,LadsPalette.TEXT);
        g.pushPose();g.translate(0,10);g.scale(2,2);g.drawCenteredText("LADS",0,0,LadsPalette.TEXT);g.popPose();
        g.drawCenteredText("C L I E N T",0,32,LadsPalette.ACCENT);g.popPose();
    }
    public static void renderButton(LadsGraphics g, int x, int y, int width, int height,
                                     String label, String icon, boolean primary, boolean hovered,
                                     boolean focused, boolean active, float hoverProgress) {
        float hover = active ? Math.max(0, Math.min(1, hoverProgress)) : 0;
        if (TitleNoir.renderButton(g, x, y, width, height, label, icon, focused, active, hover)) return;
        float lift = hover * hover * (3 - 2 * hover);
        // Hover: the button grows a little about its centre and glows.
        g.pushPose();
        g.translate(x + width / 2f, y + height / 2f);
        g.scale(1 + LIFT * lift, 1 + LIFT * lift);
        g.translate(-(x + width / 2f), -(y + height / 2f));
        glow(g, x, y, width, height, 5, lift);
        if (focused && active) roundRect(g, x - 2, y - 2, width + 4, height + 4, 7, ACCENT);
        int base = primary ? LadsPalette.PRIMARY : LadsPalette.CARD;
        int target = primary ? LadsPalette.PRIMARY_HOVER : LadsPalette.HOVER;
        roundRect(g, x, y + 2, width, height, 5, LadsPalette.pack(0x51030006, 0x51060003));
        roundRect(g, x, y, width, height, 5, active ? mix(base, target, hover) : LadsPalette.PANEL);
        g.fill(x + 5, y, x + width - 5, y + 1, primary ? LadsPalette.pack(0x66C79BFF, 0x66FF6666) : alpha(LadsPalette.pack(0x00C79BFF, 0x00FF6666), active ? 28 + (int)(hover * 62) : 12));
        int color = !active ? LadsPalette.DISABLED : TEXT;
        int iconSize = 10;
        int inset = width < 100 ? 8 : 12;
        icon(g, icon, x + inset, y + (height - iconSize) / 2, iconSize, color);
        String caption = fit(g, label, width - inset - iconSize - 24);
        g.drawText(caption, x + inset + iconSize + 8, y + (height - g.fontHeight()) / 2 + 1, color);
        if (width >= 150) {
            int arrowX = x + width - 15, arrowY = y + height / 2;
            g.pushPose();
            qaArrow("legacy", lift * 2);
            g.translate(lift * 2, 0); // eased by the frame-time hover, not rounded to whole pixels
            g.fill(arrowX - 3, arrowY - 2, arrowX - 2, arrowY + 3, color);
            g.fill(arrowX - 2, arrowY - 1, arrowX - 1, arrowY + 2, color);
            g.fill(arrowX - 1, arrowY, arrowX, arrowY + 1, color);
            g.popPose();
        }
        g.popPose();
    }

    /** How much bigger a fully hovered button draws. */
    public static final float LIFT = .04f;

    /** A soft red halo around a hovered button, breathing slowly while the pointer stays. */
    public static void glow(LadsGraphics g, int x, int y, int width, int height, int radius, float lift) {
        if (lift <= .01f) return;
        float breathe = .82f + .18f * (float) Math.sin(System.nanoTime() / 1e9 * 4.2);
        int[] alphas = {70, 42, 22, 10};
        for (int i = alphas.length; i >= 1; i--)
            roundRect(g, x - i, y - i, width + 2 * i, height + 2 * i, radius + i, alpha(LadsPalette.pack(0x008A4FE0, 0x00E0303A), Math.round(alphas[i - 1] * lift * breathe)));
    }

    /**
     * A compact button with the same hover lift and glow: an icon, followed by its label when one is given (the Essential
     * row), or the icon alone, centred (a square button, e.g. the language globe).
     */
    public static void renderCompactButton(LadsGraphics g, int x, int y, int width, int height, String icon, String label,
                                           boolean focused, boolean active, float hoverProgress) {
        float hover = active ? Math.max(0, Math.min(1, hoverProgress)) : 0;
        if (UPDATE.equals(label) && "refresh".equals(icon)) {
            renderUpdateButton(g, x, y, width, height, focused, active, hover);
            return;
        }
        if (TitleNoir.renderCompact(g, x, y, width, height, icon, label, focused, active, hover)) return;
        float lift = hover * hover * (3 - 2 * hover), scale = 1 + 2 * LIFT * lift;
        g.pushPose();
        g.translate(x + width / 2f, y + height / 2f);
        g.scale(scale, scale);
        g.translate(-(x + width / 2f), -(y + height / 2f));
        glow(g, x, y, width, height, 5, lift);
        if (focused && active) roundRect(g, x - 2, y - 2, width + 4, height + 4, 7, ACCENT);
        roundRect(g, x, y + 2, width, height, 5, LadsPalette.pack(0x51030006, 0x51060003));
        roundRect(g, x, y, width, height, 5, active ? mix(LadsPalette.CARD, LadsPalette.HOVER, hover) : LadsPalette.PANEL);
        int color = active ? TEXT : LadsPalette.DISABLED;
        if (label == null) icon(g, icon, x + (width - 10) / 2, y + (height - 10) / 2, 10, color);
        else {
            icon(g, icon, x + 6, y + (height - 10) / 2, 10, color);
            g.drawText(fit(g, label, width - COMPACT_PADDING), x + 20, y + (height - g.fontHeight()) / 2 + 1, color);
        }
        g.popPose();
    }

    /** How much bigger a hovered title button draws in the Noir layout (eased with the frame-time hover). */
    public static final float HOVER_SCALE = .03f;

    /** Starts the subtle hover scale about the button's centre; pair with g.popPose(). */
    static void hoverScale(LadsGraphics g, int x, int y, int width, int height, float hover) {
        float eased = hover * hover * (3 - 2 * hover), scale = 1 + HOVER_SCALE * eased;
        g.pushPose();
        g.translate(x + width / 2f, y + height / 2f);
        g.scale(scale, scale);
        g.translate(-(x + width / 2f), -(y + height / 2f));
    }

    /** The Update button as the launcher draws its own: a dark rounded outlined button, the circular refresh icon left of the label. */
    static void renderUpdateButton(LadsGraphics g, int x, int y, int width, int height, boolean focused, boolean active, float hover) {
        hoverScale(g, x, y, width, height, hover);
        if (focused && active) roundRect(g, x - 2, y - 2, width + 4, height + 4, 7, ACCENT);
        roundRect(g, x, y, width, height, 5, active ? mix(0xFF34353B, 0xFF55565D, hover) : LadsPalette.DISABLED);
        roundRect(g, x + 1, y + 1, width - 2, height - 2, 4, active ? mix(0xFF141416, 0xFF25262A, hover) : LadsPalette.PANEL);
        int color = active ? mix(0xFF9B9CA3, 0xFFFFFFFF, hover) : LadsPalette.DISABLED;
        int content = 10 + 5 + g.textWidth(UPDATE), left = x + Math.max(4, (width - content) / 2);
        icon(g, "refresh", left, y + (height - 10) / 2, 10, color);
        g.drawText(fit(g, UPDATE, width - (left - x) - 15 - 4), left + 15, y + (height - g.fontHeight()) / 2 + 1, color);
        g.popPose();
    }

    /** A compact button's width beyond its label: icon, gaps and edges. */
    public static final int COMPACT_PADDING = 26;

    /**
     * The top-right fullscreen toggle (title and pause menu): its two labels and its place. It is labelled while the
     * screen is at least HEADER_LABEL_MIN wide, else a square icon; the title's language globe sits left of it.
     */
    public static final String FULLSCREEN = "Fullscreen", WINDOWED = "Windowed";
    public static final int HEADER_SIZE = 20, HEADER_GAP = 4, HEADER_LABEL_MIN = 300;

    /** The fullscreen toggle's width: the wider of its two labels (so it never resizes when toggled) plus icon and edges. */
    public static int fullscreenWidth(int screenWidth, int widestLabel) {
        return screenWidth >= HEADER_LABEL_MIN ? widestLabel + COMPACT_PADDING : HEADER_SIZE;
    }

    /** Its left edge: the right edge stays 6 from the screen's. */
    public static int fullscreenX(int screenWidth, int width) { return screenWidth - 6 - width; }

    /** The language globe's left edge, a gap left of the fullscreen toggle. */
    public static int languageX(int screenWidth, int fullscreenWidth) {
        return fullscreenX(screenWidth, fullscreenWidth) - HEADER_GAP - HEADER_SIZE;
    }

    /** The title's layout toggle, labelled Layout, it opens a Legacy / New list; below TOGGLE_LABEL_MIN wide a square icon, left of the language globe. */
    public static final String LAYOUT = "Layout", LAYOUT_LEGACY = "Legacy", LAYOUT_NEW = "New";
    public static final int TOGGLE_LABEL_MIN = 400;

    public static String layoutToggleLabel() {
        return LAYOUT;
    }

    public static int layoutToggleWidth(int screenWidth, int widestLabel) {
        return screenWidth >= TOGGLE_LABEL_MIN ? widestLabel + COMPACT_PADDING : HEADER_SIZE;
    }

    /** The Panorama button (opens the list of panoramas), left of the layout toggle: a square icon in the legacy layout (its logo is centred) and below PANORAMA_LABEL_MIN wide. */
    public static final String CHANGE_PANORAMA = "Panorama";
    public static final int PANORAMA_LABEL_MIN = 560;

    public static int panoramaButtonWidth(int screenWidth, int labelWidth, boolean legacy) {
        return !legacy && screenWidth >= PANORAMA_LABEL_MIN ? labelWidth + COMPACT_PADDING : HEADER_SIZE;
    }

    /** The Update button, shown only while the launcher has an update ready (LauncherUpdate): as wide as panoramaButtonWidth makes its
     *  label, left of the language globe. */
    public static final String UPDATE = "Update", UPDATE_TOOLTIP = "Update The Lads Client: the game closes, updates and starts again";

    public static int updateButtonX(int languageX, int width) {
        return languageX - HEADER_GAP - width;
    }

    /** The pause menu's button icons: their size and gap to the label, centred together with it. */
    public static final int LABEL_ICON = 10, LABEL_ICON_GAP = 4;

    /** Whether a label textWidth wide and its icon fit a button width wide, 4 clear at each edge: a narrower button keeps its label alone. */
    public static boolean iconFits(int width, int textWidth) {
        return LABEL_ICON + LABEL_ICON_GAP + textWidth + 8 <= width;
    }

    /** Where a label textWidth wide starts when centred together with its icon in a button at x, width wide. */
    public static int iconLabelX(int x, int width, int textWidth) {
        return Math.max(x + 4, x + (width - LABEL_ICON - LABEL_ICON_GAP - textWidth) / 2) + LABEL_ICON + LABEL_ICON_GAP;
    }

    /** The icon before a label placed by iconLabelX, with the label's drop shadow. */
    public static void renderLabelIcon(LadsGraphics g, String icon, int x, int y, int width, int height, int textWidth, int color) {
        int ix = iconLabelX(x, width, textWidth) - LABEL_ICON - LABEL_ICON_GAP, iy = y + (height - LABEL_ICON) / 2;
        icon(g, icon, ix + 1, iy + 1, LABEL_ICON, color & 0xFF000000 | (color & 0xFCFCFC) >> 2);
        icon(g, icon, ix, iy, LABEL_ICON, color);
    }

    private static void ridge(LadsGraphics g, int[] heights, int width, int bottom, int color) {
        // Bound work even at 4K or GUI scale 1; each layer uses at most 240 strips.
        int strips = Math.min(240, Math.max(1, width / 2));
        for (int strip = 0; strip < strips; strip++) {
            int x = strip * width / strips, end = (strip + 1) * width / strips;
            float sample = (float) strip * (heights.length - 1) / strips;
            int i = (int) sample;
            int top = (int)(heights[i] + (heights[i + 1] - heights[i]) * (sample - i));
            g.fill(x, top, end, bottom, color);
        }
    }

    private static void scaledText(LadsGraphics g, String text, int x, int y, float scale, int color) {
        g.pushPose();
        g.translate(x, y);
        g.scale(scale, scale);
        g.drawText(text, 0, 0, color);
        g.popPose();
    }

    private static void mark(LadsGraphics g, int x, int y, int color) {
        g.fill(x, y, x + 5, y + 20, color);
        g.fill(x, y + 15, x + 18, y + 20, color);
        g.fill(x + 10, y, x + 15, y + 11, color);
        g.fill(x + 10, y + 6, x + 22, y + 11, color);
    }

    /** 10x10 pixel icons, one string per row ('#' drawn). */
    private static final java.util.Map<String, String[]> PIXEL_ICONS = java.util.Map.of(
        "settings", new String[] {"....##....", ".#.####.#.", "..######..", ".###..###.", "###....###",
                                  "###....###", ".###..###.", "..######..", ".#.####.#.", "....##...."},
        "dots", new String[] {"", "", "", "", "##..##..##", "##..##..##"},
        "stats", new String[] {"........##", "........##", "....##..##", "....##..##", "....##..##",
                               "##..##..##", "##..##..##", "##..##..##", "##..##..##", "##..##..##"},
        "advancements", new String[] {".########.", "#.######.#", "#.######.#", ".#.####.#.", "...####...",
                                      "....##....", "....##....", "...####...", "..######..", "..######.."},
        "lads", new String[] {"##..##....", "##..##....", "##..##....", "##..######", "##..######",
                              "##........", "##........", "##........", "########..", "########.."},
        "replay", new String[] {"", "##########", "#........#", "#...#....#", "#...##...#",
                                "#...###..#", "#...##...#", "#...#....#", "#........#", "##########"},
        "camera", new String[] {"", "..###.....", "##########", "####..####", "###....###",
                                "###....###", "####..####", "##########", "##########"},
        "switch", new String[] {"......#...", "......##..", "#########.", "......##..", "......#...",
                                "...#......", "..##......", ".#########", "..##......", "...#......"},
        "quit", new String[] {"....##....", "....##....", "..#.##.#..", ".#..##..#.", "#...##...#",
                              "#........#", "#........#", ".#......#.", "..######..", ".........."},
        "globe", new String[] {"...####...", ".##.##.##.", "#...##...#", "##########", "##########",
                               "#...##...#", ".##.##.##.", "...####...", "..........", ".........."});

    /**
     * The icon of this kind (lowercase: "copy", "edit", "delete", "refresh", "folder", "play"...; the names of tools/icons/icons.json)
     * size by size at x, y, tinted by {@code c} (ARGB). The Flaticon glyph where the version draws it (LadsGraphics.drawIcon), else
     * the pixel icon, or for a name without either the plain squares.
     */
    public static void icon(LadsGraphics g, String kind, int x, int y, int size, int c) {
        int cell = IconAtlas.cell(kind);
        if (cell >= 0 && g.drawIcon(cell, x, y, size, c)) return;
        String[] rows = PIXEL_ICONS.get(kind);
        if (rows != null) {
            for (int row = 0; row < rows.length; row++)
                for (int start = rows[row].indexOf('#'), end; start >= 0; start = rows[row].indexOf('#', end)) {
                    end = start;
                    while (end < rows[row].length() && rows[row].charAt(end) == '#') end++;
                    g.fill(x + start, y + row, x + end, y + row + 1, c);
                }
            return;
        }
        switch (kind) {
            case "play" -> {
                for (int i = 0; i < size / 2; i++) g.fill(x + i, y + i, x + i + 1, y + size - i, c);
            }
            case "layout" -> {
                g.fill(x, y + 1, x + 10, y + 2, c);
                g.fill(x, y + 8, x + 10, y + 9, c);
                g.fill(x + 9, y + 2, x + 10, y + 8, c);
                g.fill(x, y + 2, x + 4, y + 8, c);
            }
            case "user" -> {
                g.fill(x + 3, y, x + size - 3, y + 4, c);
                g.fill(x + 1, y + 6, x + size - 1, y + size, c);
            }
            case "server", "network", "realms" -> {
                for (int i = 0; i < 3; i++) {
                    g.fill(x, y + i * 4, x + size, y + i * 4 + 2, c);
                    g.fill(x + size - 2, y + i * 4, x + size - 1, y + i * 4 + 1, LadsPalette.PRIMARY_PRESSED);
                }
            }
            case "access" -> {
                g.fill(x + 4, y, x + 6, y + 2, c);
                g.fill(x, y + 3, x + 10, y + 4, c);
                g.fill(x + 4, y + 4, x + 6, y + 7, c);
                g.fill(x + 2, y + 7, x + 4, y + 10, c);
                g.fill(x + 6, y + 7, x + 8, y + 10, c);
            }
            case "language" -> {
                g.fill(x, y + 1, x + size, y + 2, c);
                g.fill(x + 4, y, x + 5, y + size, c);
                g.fill(x + 1, y + size - 2, x + size - 1, y + size - 1, c);
                g.fill(x + 1, y + 3, x + 2, y + 7, c);
                g.fill(x + size - 2, y + 3, x + size - 1, y + 7, c);
            }
            case "fullscreen", "windowed" -> {
                // The usual fullscreen glyph: four corner brackets, opening outward (enter) or inward (leave).
                int t = Math.max(1, size / 8), arm = Math.max(3, size * 3 / 8);
                boolean in = kind.equals("windowed");
                for (int corner = 0; corner < 4; corner++) {
                    boolean right = corner % 2 == 1, bottom = corner >= 2;
                    int cx = right ? x + size - t : x, cy = bottom ? y + size - t : y;
                    int dx = right ? -1 : 1, dy = bottom ? -1 : 1;
                    if (in) { cx += dx * (arm - t); cy += dy * (arm - t); dx = -dx; dy = -dy; }
                    int ax = dx > 0 ? cx : cx + t - arm, ay = dy > 0 ? cy : cy + t - arm;
                    g.fill(ax, cy, ax + arm, cy + t, c);
                    g.fill(cx, ay, cx + t, ay + arm, c);
                }
            }
            case "social", "friends" -> {
                g.fill(x + 1, y + 1, x + 4, y + 4, c);
                g.fill(x, y + 5, x + 5, y + 9, c);
                g.fill(x + 6, y, x + 9, y + 3, c);
                g.fill(x + 5, y + 4, x + 10, y + 8, c);
            }
            case "wardrobe" -> {
                g.fill(x, y + 1, x + 10, y + 4, c);
                g.fill(x + 2, y + 4, x + 8, y + 10, c);
            }
            case "pictures" -> {
                g.fill(x, y + 1, x + 10, y + 2, c);
                g.fill(x, y + 8, x + 10, y + 9, c);
                g.fill(x, y + 2, x + 1, y + 8, c);
                g.fill(x + 9, y + 2, x + 10, y + 8, c);
                g.fill(x + 2, y + 6, x + 5, y + 8, c);
                g.fill(x + 4, y + 4, x + 8, y + 8, c);
            }
            case "host" -> {
                for (int i = 0; i < 5; i++) g.fill(x + 4 - i, y + i, x + 6 + i, y + i + 1, c);
                g.fill(x + 1, y + 5, x + 9, y + 10, c);
            }
            case "star" -> {
                g.fill(x + 4, y, x + 5, y + 3, c);
                g.fill(x, y + 3, x + 9, y + 5, c);
                g.fill(x + 2, y + 5, x + 7, y + 7, c);
                g.fill(x + 1, y + 7, x + 3, y + 9, c);
                g.fill(x + 6, y + 7, x + 8, y + 9, c);
            }
            case "record" -> { // always red, as on every recorder
                for (int row = 0; row < size; row++) {
                    double dy = row + .5 - size / 2.0;
                    int half = (int) Math.round(Math.sqrt(size * size / 4.0 - dy * dy)), middle = x + size / 2;
                    g.fill(middle - half, y + row, middle + half, y + row + 1, 0xFFFF3B55);
                }
            }
            case "stop" -> g.fill(x + 1, y + 1, x + size - 1, y + size - 1, c);
            case "pause" -> {
                int bar = Math.max(2, size * 3 / 10);
                g.fill(x + 1, y + 1, x + 1 + bar, y + size - 1, c);
                g.fill(x + size - 1 - bar, y + 1, x + size - 1, y + size - 1, c);
            }
            case "close" -> {
                for (int i = 1; i < size - 1; i++) {
                    int a = Math.min(i, size - 3);
                    g.fill(x + a, y + i, x + a + 2, y + i + 1, c);
                    g.fill(x + size - 2 - a, y + i, x + size - a, y + i + 1, c);
                }
            }
            default -> {
                for (int row = 0; row < 2; row++) for (int col = 0; col < 2; col++)
                    g.fill(x + col * 6, y + row * 6, x + col * 6 + 4, y + row * 6 + 4, c);
            }
        }
    }

    private static void disk(LadsGraphics g, int cx, int cy, int radius, int color) {
        for (int y = -radius; y <= radius; y++) {
            int half = (int)Math.sqrt(radius * radius - y * y);
            g.fill(cx - half, cy + y, cx + half + 1, cy + y + 1, color);
        }
    }

    static void roundRect(LadsGraphics g, int x, int y, int w, int h, int radius, int color) {
        int r = Math.min(radius, Math.min(w, h) / 2);
        // Full-width strips, one per run of corner rows with the same inset, then the body: the same pixels as a centre column, two side
        // columns and four corner pieces per row, in a few fills instead of 3 + 4r (on 26.3 every fill scans the GUI layer for overlaps).
        int row = 0;
        while (row < r) {
            int inset = cornerInset(r, row), end = row + 1;
            if (inset == 0) break;
            while (end < r && cornerInset(r, end) == inset) end++;
            g.fill(x + inset, y + row, x + w - inset, y + end, color);
            g.fill(x + inset, y + h - end, x + w - inset, y + h - row, color);
            row = end;
        }
        if (h > 2 * row) g.fill(x, y + row, x + w, y + h - row, color);
    }

    private static int cornerInset(int r, int row) {
        return r - (int)Math.sqrt(r * r - (r - row - 1) * (r - row - 1));
    }

    static String fit(LadsGraphics g, String value, int width) {
        if (value == null) return "";
        if (g.textWidth(value) <= width) return value;
        int end = value.length();
        while (end > 0 && g.textWidth(value.substring(0, end) + "...") > width) end--;
        return end == 0 ? "" : value.substring(0, end) + "...";
    }

    private static int alpha(int rgb, int alpha) { return (alpha << 24) | (rgb & 0xFFFFFF); }
    private static int mix(int a, int b, float t) {
        int result = 0;
        for (int shift = 0; shift <= 24; shift += 8)
            result |= ((int)(((a >>> shift) & 255) * (1 - t) + ((b >>> shift) & 255) * t)) << shift;
        return result;
    }
}
