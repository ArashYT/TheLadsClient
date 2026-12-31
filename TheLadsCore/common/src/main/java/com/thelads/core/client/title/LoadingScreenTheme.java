package com.thelads.core.client.title;

import com.thelads.core.client.bridge.LadsGraphics;
import com.thelads.core.client.gui.LadsPalette;

/**
 * The Lads loading screen, replacing Mojang Studios' on every version: burgundy gradient, the Lads Client wordmark, a
 * Windows-style ring of chasing dots and a thin progress bar. Everything moves with the clock, never with a frame count.
 */
public final class LoadingScreenTheme {
    /** Classpath PNG, read straight from the jar: resource packs are not loaded yet at startup. */
    // The property, not PackProfile: the Forge early window compiles this file without the config package.
    private static final boolean PACK = "arash-ryleigh".equals(System.getProperty("lads.packProfile"));
    public static final String LOGO = PACK ? "/assets/theladscore/logo/lads_client_2line_sunflower.png" : "/assets/theladscore/textures/gui/loading_logo.png";
    public static final int LOGO_WIDTH = PACK ? 934 : 1024, LOGO_HEIGHT = PACK ? 584 : 163;
    /** Sunflower MC only: the logo cut into three stacked layers (letters, flowers, hearts) for the intro; null elsewhere. */
    public static final String LOGO_PARTS = PACK ? "/assets/theladscore/logo/sunflower_parts.png" : null;
    public static final int LOGO_LAYERS = 3;
    public static final int DOTS = 5;
    private static final double CYCLE = 5.5, DOT_DELAY = .24;
    // Keyframes of one dot (fraction of the cycle, degrees clockwise from 12 o'clock): a fast start from the bottom, a slow
    // pass over the top, a fast lap, a second slow pass, a fast run home, then hidden until the next cycle.
    private static final double[] KEY_TIME = {0, .07, .30, .39, .70, .75};
    private static final double[] KEY_ANGLE = {180, 300, 410, 645, 770, 900};
    private static final int[] KEY_EASE = {1, 0, 2, 0, 1}; // 0 linear, 1 ease-out, 2 ease-in-out
    private static final int DISC_DETAIL = 4; // discs are drawn at 1/4 GUI pixel for smooth sub-pixel motion
    private LoadingScreenTheme() {}

    @FunctionalInterface
    public interface Logo { void draw(int x, int y, int width, int height, float alpha); }

    /** A logo that can also draw one piece of itself, for the Sunflower MC intro. */
    public interface PartLogo extends Logo {
        /** False while the layered picture is not loaded: the whole logo is drawn instead. */
        boolean parts();
        /** Rectangle (sx, sy, sw, sh) of {@code layer}, in logo pixels, drawn at (x, y) with {@code scale} GUI px per logo px. */
        void part(int layer, int sx, int sy, int sw, int sh, float x, float y, float scale, float alpha);
    }

    // The intro, in seconds: letters one by one, then the garland grows out from the middle, the alliums, last the hearts.
    private static final int[] LETTER_CUTS = {0, 210, 317, 412, 497, 594, 724, 821, 934}; // S U N F L O W E R
    private static final int ROW_SPLIT = 323, MC_SPLIT = 488, LOGO_MID = 467;
    private static final double LETTER_START = .15, LETTER_STEP = .07, LETTER_TIME = .32, GARLAND_START = 1.15, GARLAND_TIME = .7;
    private static final int[][] HEARTS = {{590, 147, 42, 40}, {232, 374, 40, 40}, {550, 386, 48, 44}};
    private static long introLast;
    private static double intro;
    private static float introAlpha;

    /** QA only (-Dthelads.qaIntroStep=seconds): a fixed step per drawn frame, for filming the intro frame by frame. */
    private static final double QA_STEP = Double.parseDouble(System.getProperty("thelads.qaIntroStep", "0"));

    /** The intro's own clock: starts over with each new loading screen and never jumps ahead over a slow frame. */
    private static double introClock(float alpha) {
        long now = System.nanoTime();
        double gap = (now - introLast) / 1e9;
        if (introLast == 0 || introAlpha <= .05f && alpha > introAlpha || gap > 1.5 && (introAlpha < 1 || alpha < 1)) intro = 0;
        else intro += QA_STEP > 0 ? QA_STEP : Math.min(gap, .05);
        introLast = now;
        introAlpha = alpha;
        return intro;
    }

    /** 0..1 of a pop that starts at {@code start} and lasts {@code time}. */
    static float popProgress(double t, double start, double time) {
        return (float)Math.max(0, Math.min(1, (t - start) / time));
    }

    /** Ease-out with a small overshoot: 0 at 0, 1 at 1, a little above 1 just before the end. */
    static float backOut(float p) {
        float q = p - 1;
        return 1 + 2.70158f * q * q * q + 1.70158f * q * q;
    }

    /** One piece popping in around the pivot (px, py): grows from {@code from} to full size, fades in, sinks {@code lift} px. */
    private static void pop(PartLogo logo, int x, int y, float k, float alpha, int layer, int sx, int sy, int sw, int sh,
                            float px, float py, float p, float from, float lift, float pulse) {
        if (p <= 0) return;
        float s = k * (from + (1 - from) * backOut(p)) * pulse;
        float rise = lift * (1 - p) * (1 - p);
        logo.part(layer, sx, sy, sw, sh, x + px * k - (px - sx) * s, y + (py + rise) * k - (py - sy) * s, s, alpha * Math.min(1, p * 2.5f));
    }

    private static void drawIntro(PartLogo logo, int x, int y, int width, float alpha, double t) {
        float k = width / (float)LOGO_WIDTH;
        for (int i = 0; i < LETTER_CUTS.length - 1; i++)
            pop(logo, x, y, k, alpha, 0, LETTER_CUTS[i], 0, LETTER_CUTS[i + 1] - LETTER_CUTS[i], ROW_SPLIT,
                (LETTER_CUTS[i] + LETTER_CUTS[i + 1]) / 2f, 240, popProgress(t, LETTER_START + LETTER_STEP * i, LETTER_TIME), .7f, 36, 1);
        double mc = LETTER_START + LETTER_STEP * (LETTER_CUTS.length - 1);
        pop(logo, x, y, k, alpha, 0, 0, ROW_SPLIT, MC_SPLIT, LOGO_HEIGHT - ROW_SPLIT, 410, 415, popProgress(t, mc, LETTER_TIME), .7f, 36, 1);
        pop(logo, x, y, k, alpha, 0, MC_SPLIT, ROW_SPLIT, LOGO_WIDTH - MC_SPLIT, LOGO_HEIGHT - ROW_SPLIT, 545, 415,
            popProgress(t, mc + LETTER_STEP, LETTER_TIME), .7f, 36, 1);

        // The garland (and the logo's soft shadow) grows from the middle outwards: strips that fade in as the edge passes.
        float wipe = popProgress(t, GARLAND_START, GARLAND_TIME);
        if (wipe >= 1) logo.part(1, 0, 0, LOGO_WIDTH, ROW_SPLIT, x, y, k, alpha);
        else if (wipe > 0) {
            float soft = 120, reach = (float)Math.sin(wipe * Math.PI / 2) * (LOGO_MID + soft);
            for (int sx = 0; sx < LOGO_WIDTH; sx += 16) {
                int sw = Math.min(16, LOGO_WIDTH - sx);
                float shown = Math.min(1, (reach - Math.abs(sx + sw / 2f - LOGO_MID)) / soft);
                if (shown > 0) logo.part(1, sx, 0, sw, ROW_SPLIT, x + sx * k, y, k, alpha * shown);
            }
        }
        pop(logo, x, y, k, alpha, 1, 0, ROW_SPLIT, LOGO_MID, LOGO_HEIGHT - ROW_SPLIT, 295, 395, popProgress(t, 1.5, .35), .8f, 0, 1);
        pop(logo, x, y, k, alpha, 1, LOGO_MID, ROW_SPLIT, LOGO_WIDTH - LOGO_MID, LOGO_HEIGHT - ROW_SPLIT, 640, 395,
            popProgress(t, 1.62, .35), .8f, 0, 1);

        for (int i = 0; i < HEARTS.length; i++) {
            int[] h = HEARTS[i];
            double start = 2 + .15 * i;
            float p = popProgress(t, start, .35);
            // Once in, each heart keeps beating softly.
            float pulse = p < 1 ? 1 : 1 + .07f * (float)Math.sin((t - start - .35) * 3.2);
            pop(logo, x, y, k, alpha, 2, h[0], h[1], h[2], h[3], h[0] + h[2] / 2f, h[1] + h[3] / 2f, p, .2f, 0, pulse);
        }
    }

    /** Each dot's angle in degrees clockwise from 12 o'clock, or NaN while that dot is hidden. */
    public static double[] dotAngles(double seconds) {
        double[] angles = new double[DOTS];
        for (int i = 0; i < DOTS; i++) {
            double t = ((seconds - i * DOT_DELAY) / CYCLE) % 1;
            angles[i] = dotAngle(t < 0 ? t + 1 : t);
        }
        return angles;
    }

    static double dotAngle(double t) {
        if (t >= KEY_TIME[KEY_TIME.length - 1]) return Double.NaN;
        int k = 0;
        while (t >= KEY_TIME[k + 1]) k++;
        double p = (t - KEY_TIME[k]) / (KEY_TIME[k + 1] - KEY_TIME[k]);
        p = switch (KEY_EASE[k]) {
            case 1 -> Math.sin(p * Math.PI / 2);
            case 2 -> (1 - Math.cos(p * Math.PI)) / 2;
            default -> p;
        };
        return (KEY_ANGLE[k] + (KEY_ANGLE[k + 1] - KEY_ANGLE[k]) * p) % 360;
    }

    /**
     * One frame. {@code alpha} fades the whole screen, {@code barAlpha} only the progress bar (vanilla hides the bar first);
     * {@code progress} is vanilla's smoothed 0..1 reload progress.
     */
    public static void render(LadsGraphics g, int width, int height, float progress, float alpha, float barAlpha, Logo logo) {
        if (alpha <= 0) return;
        int bg = getBackgroundColor();
        for (int i = 0; i < 32; i++)
            g.fill(0, i * height / 32, width, (i + 1) * height / 32, fade(mix(LadsPalette.BACKGROUND, bg, i / 31f), alpha));
        // The pack's two-line logo is far taller than the wordmark: narrower, so the dots and the bar keep their room.
        int logoWidth = Math.max(1, PACK ? Math.min(width * 30 / 100, height * 2 / 3) : Math.min(width * 46 / 100, height * 2));
        int logoHeight = logoWidth * LOGO_HEIGHT / LOGO_WIDTH;
        int cx = width / 2, logoY = height * 2 / 5 - logoHeight / 2;
        // A soft band of light behind the wordmark: rows fading out from its centre line.
        int glowCenter = logoY + logoHeight / 2, glowHalf = Math.max(8, logoHeight * 2);
        int glow = getGlowColor();
        for (int i = 0; i < 40; i++) {
            double d = (i + .5) / 20 - 1;
            g.fill(0, glowCenter - glowHalf + i * glowHalf / 20, width, glowCenter - glowHalf + (i + 1) * glowHalf / 20,
                fade(glow, alpha * (float)Math.exp(-d * d * 4)));
        }
        if (PACK && logo instanceof PartLogo pieces && pieces.parts())
            drawIntro(pieces, cx - logoWidth / 2, logoY, logoWidth, alpha, introClock(alpha));
        else logo.draw(cx - logoWidth / 2, logoY, logoWidth, logoHeight, alpha);

        float ring = Math.max(7, Math.min(24, height * .048f)), dot = Math.max(1.2f, ring * .15f);
        float cy = logoY + logoHeight + Math.max(ring * 2.2f, height * .14f);
        int radius = Math.round(dot * DISC_DETAIL);
        for (double angle : dotAngles(System.nanoTime() / 1e9)) {
            if (Double.isNaN(angle)) continue;
            double rad = Math.toRadians(angle);
            g.pushPose();
            g.translate(cx + (float)(Math.sin(rad) * ring), cy - (float)(Math.cos(rad) * ring));
            g.scale(1f / DISC_DETAIL, 1f / DISC_DETAIL);
            // Each row's partly covered end pixels get partial alpha: smooth edges without textures.
            for (int y = -radius; y < radius; y++) {
                double edge = Math.sqrt(Math.max(0, radius * radius - (y + .5) * (y + .5)));
                int half = (int)edge;
                g.fill(-half, y, half, y + 1, fade(LadsPalette.TEXT, alpha));
                int rim = fade(LadsPalette.TEXT, alpha * (float)(edge - half));
                g.fill(-half - 1, y, -half, y + 1, rim);
                g.fill(half, y, half + 1, y + 1, rim);
            }
            g.popPose();
        }

        float shown = alpha * Math.max(0, Math.min(1, barAlpha));
        if (shown <= 0) return;
        int barWidth = Math.max(40, logoWidth * 2 / 5), barY = Math.round(cy + ring + Math.max(10, height * .06f));
        int barX = cx - barWidth / 2, filled = Math.round(barWidth * Math.max(0, Math.min(1, progress)));
        g.fill(barX, barY, barX + barWidth, barY + 2, fade(LadsPalette.BORDER, shown * .8f));
        g.fill(barX, barY, barX + filled, barY + 2, fade(getBarColor(), shown));
    }

    private static int fade(int argb, float alpha) {
        return Math.round((argb >>> 24) * Math.max(0, Math.min(1, alpha))) << 24 | argb & 0xFFFFFF;
    }

    private static int mix(int a, int b, float t) {
        int result = 0;
        for (int shift = 0; shift <= 24; shift += 8)
            result |= ((int)(((a >>> shift) & 255) * (1 - t) + ((b >>> shift) & 255) * t)) << shift;
        return result;
    }

    public static int getBackgroundColor() { return parseColorProperty("thelads.loadingBg", PACK ? 0xFF24143D : 0xFF30111C); }
    public static int getGlowColor() { return parseColorProperty("thelads.loadingGlow", PACK ? 0x3A7A5CC2 : 0x3A8B0000); }
    public static int getBarColor() { return parseColorProperty("thelads.loadingBar", LadsPalette.ACCENT); }

    public static int parseColorProperty(String propName, int fallback) {
        String prop = System.getProperty(propName);
        if (prop != null && !prop.trim().isEmpty()) {
            try {
                prop = prop.trim();
                if (prop.startsWith("#")) prop = prop.substring(1);
                if (prop.startsWith("0x") || prop.startsWith("0X")) prop = prop.substring(2);
                long val = Long.parseLong(prop, 16);
                if (prop.length() <= 6) val |= 0xFF000000L;
                return (int) val;
            } catch (Exception ignored) {}
        }
        return fallback;
    }
}
