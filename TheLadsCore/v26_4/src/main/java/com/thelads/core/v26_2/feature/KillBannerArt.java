package com.thelads.core.v26_2.feature;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.thelads.core.client.killbanner.KillBannerExtras;
import com.thelads.core.client.killbanner.KillBannerFx;
import com.thelads.core.client.killbanner.KillBannerPlayer;
import com.thelads.core.client.killbanner.KillBannerStrip;
import com.thelads.core.client.killbanner.KillBannerStyle;
import com.thelads.core.modules.KillBannerModule;
import java.io.IOException;
import java.io.InputStream;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;

/**
 * Draws a skin banner where Valorant puts it: Reaver's and Rogue's recoloured frames (KillBannerPlayer.Frame) or a Kingdom
 * Archives skin's layers in motion (KillBannerPlayer.Layers), with their overlays. Art is loaded once and let go a minute
 * after it was last drawn (the picker can show every skin's).
 */
final class KillBannerArt {
    /** A loaded texture and when it was last drawn. */
    private static final class Sprite {
        final Identifier id;
        final int width, height;
        long used;
        Sprite(Identifier id, int width, int height) { this.id = id; this.width = width; this.height = height; }
        Identifier id() { return id; }
        int width() { return width; }
        int height() { return height; }
    }
    private static final class Live {
        TextureResources resources;
        NativeImage pixels;
        Identifier id;
        KillBannerStrip strip;
        int frame = -1, variant = -1;
        byte[] copy;
        long used;
    }
    private static final String DIR = "/assets/theladscore/killbanner/", SHADOW = DIR + "shadow.png",
        MARK = DIR + "mark.png", MARK_THIN = DIR + "mark_thin.png", HEADSHOT = DIR + "headshot.png", HS_MARK = DIR + "hs_mark.png",
        LABEL_BOX = DIR + "label_box.png";
    private static final Map<String, Sprite> SPRITES = new HashMap<>();
    private static final Map<KillBannerStyle, Live> LIVE = new EnumMap<>(KillBannerStyle.class);
    private static final Map<KillBannerStyle, int[]> BOUNDS = new EnumMap<>(KillBannerStyle.class);
    private static final int[] PHASEGUARD_COLORS = { 0xED6D3B, 0x008BBD, 0x68BD42, 0xD6D642 };
    private static final long IDLE = 60_000_000_000L;
    private static long now, swept, warmed;

    private KillBannerArt() {}

    /** Reaver's or Rogue's frame at Valorant's place and size: the ring centre at 79.4% of the screen height, 1.15 px a cell pixel at 1080p. */
    static void draw(GuiGraphicsExtractor g, KillBannerStyle style, int variant, int kills, KillBannerStrip strip,
                     KillBannerPlayer.Frame f, float size, boolean mark, boolean label) {
        strip(g, style, variant, kills, strip, f, g.guiWidth() / 2f, g.guiHeight() * .794f, scale(g, size), mark, label);
    }

    /**
     * A Kingdom Archives skin's layers, at the same place and size; {@code mark} off leaves out the kill mark and its red
     * flicker, {@code label} off the HEADSHOT label.
     */
    static void draw(GuiGraphicsExtractor g, KillBannerStyle style, int variant, int kills, KillBannerPlayer.Layers l, float size, boolean mark, boolean label) {
        still(g, style, variant, kills, l, g.guiWidth() / 2f, g.guiHeight() * .794f, scale(g, size), mark, label);
    }

    /** The Kill Mark option, for the settings preview. */
    private static boolean markOn() {
        return !(NativeQualityOfLife.module("KillBanner") instanceof KillBannerModule module) || module.killMark.get();
    }

    /** The Headshot Banner option, for the settings preview. */
    private static boolean labelOn() {
        return !(NativeQualityOfLife.module("KillBanner") instanceof KillBannerModule module) || module.headshotBanner.get();
    }

    private static float scale(GuiGraphicsExtractor g, float size) {
        return g.guiHeight() * KillBannerStyle.SCREEN_SCALE / 1080f * size;
    }

    /** The banner with its ring centre at x, y and k GUI pixels a cell pixel. */
    private static void strip(GuiGraphicsExtractor g, KillBannerStyle style, int variant, int kills, KillBannerStrip strip,
                              KillBannerPlayer.Frame f, float x, float y, float k, boolean mark, boolean label) {
        now = System.nanoTime();
        var pose = g.pose();
        pose.pushMatrix();
        try {
            pose.translate(x, y);
            pose.scale(k, k);
            pose.translate(-style.anchorX, -style.anchorY);
            if (f.shadowAlpha() > 0) {
                Sprite shadow = sprite(SHADOW);
                float d = style.ring * KillBannerStyle.SHADOW_SIZE;
                quad(g, shadow, style.anchorX - d / 2, style.anchorY + f.iconY() - d / 2, d / shadow.width(), argb(0, f.shadowAlpha()));
            }
            if (f.drawnExit()) {
                quad(g, exitLayer(style, kills, variant, strip, false), 0, 0, 1, argb(0xFFFFFF, f.restAlpha()));
                if (f.iconAlpha() > 0)
                    iconLayer(g, style, exitLayer(style, kills, variant, strip, true), f.iconScale(), argb(0xFFFFFF, f.iconAlpha()));
            } else {
                Identifier frame = frame(style, variant, strip, f.stripFrame());
                g.blit(GuiPipeline.TEXTURED, frame, 0, 0, 0, 0, strip.width, strip.height, strip.width, strip.height, -1);
            }
            pose.translate(0, f.iconY()); // the overlays sit on the icon, wherever the strip has it
            if (f.heartAlpha() > 0) iconLayer(g, style, sprite(style.asset("heart.png")), f.iconScale(), argb(0xFFFFFF, f.heartAlpha()));
            if (mark && f.strobe() > 0) iconLayer(g, style, sprite(style.asset("tint.png")), f.iconScale(),
                argb(KillBannerPlayer.STROBE_RED & 0xFFFFFF, f.strobe()));
            if (mark && f.markSize() > 0) {
                float cx = style.anchorX, cy = style.anchorY + style.markY * f.iconScale();
                mark(g, sprite(MARK_THIN), cx, cy, f.markSize(), f.markColor(), f.markThinAlpha());
                mark(g, sprite(MARK), cx, cy, f.markSize(), f.markColor(), f.markAlpha());
            }
            if (label && f.labelAlpha() > 0) label(g, style, variant, style.anchorX, style.anchorY + style.labelY, f.labelAlpha());
        } finally {
            pose.popMatrix();
        }
    }

    /**
     * A Kingdom Archives skin (its art in its own pixels) with its ring centre at x, y and k GUI pixels a cell pixel: the frame,
     * ring, emblem and a pip for each kill as they move in, the game's FX flipbooks in the skin's colour behind them, the kill
     * mark and the HEADSHOT label. A Banner Swap skin's art for this kill count turns out of the previous one's.
     */
    private static void still(GuiGraphicsExtractor g, KillBannerStyle style, int variant, int kills, KillBannerPlayer.Layers l,
                              float x, float y, float k, boolean mark, boolean label) {
        now = System.nanoTime();
        var pose = g.pose();
        pose.pushMatrix();
        try {
            pose.translate(x, y);
            pose.scale(k * KillBannerStyle.ART_SCALE, k * KillBannerStyle.ART_SCALE);
            int accent = style.accent(variant), shade = grey(l.emblemShade());
            float r = style.ring, ey = l.emblemY(), es = l.emblemScale() * (mark ? l.emblemFlick() : 1);
            if (l.shadowAlpha() > 0) centred(g, sprite(SHADOW), 0, 0, r * KillBannerStyle.SHADOW_SIZE / sprite(SHADOW).width(), argb(0, l.shadowAlpha()));
            if (l.fx() >= 0) fx(g, style, variant, kills, l.fx(), accent);
            extras(g, KillBannerExtras.behind(style, variant, kills, l));
            if (style.type == KillBannerStyle.Type.BANNER_SWAP) {
                float s = 1.25f * es;
                if (l.tier() < 1) centred(g, sprite(style.swapAsset(kills - 1)), 0, ey, s, argb(shade, l.emblemAlpha() * (1 - l.tier())));
                centred(g, sprite(style.swapAsset(kills)), 0, ey, s, argb(shade, l.emblemAlpha() * l.tier()));
            } else {
                if (style.hasFrame) centred(g, sprite(style.frameAsset(variant)), 0, 0, l.frameScale(), argb(0xFFFFFF, l.frameAlpha()));
                if (style.hasRing) centred(g, sprite(style.ringAsset(variant)), 0, 0, l.ringScale(), argb(0xFFFFFF, l.ringAlpha()));
                if (style.hasEmblem) {
                    int base = style.type == KillBannerStyle.Type.PHASEGUARD ? PHASEGUARD_COLORS[Math.max(0, Math.min(3, variant))] : 0xFFFFFF;
                    int color = multiply(mix(base, KillBannerPlayer.STROBE_RED & 0xFFFFFF, mark ? l.strobe() : 0), shade);
                    String badge = l.headshot() ? style.headshotEmblemAsset(variant) : null;
                    centred(g, sprite(badge != null ? badge : style.emblemAsset(variant)), 0, ey, es, argb(color, l.emblemAlpha()));
                }
                if (style.hasPip && l.pipAlpha() > 0) {
                    // Each pip as the game builds it: its Up texture under its hover texture, lit in the skin's colour.
                    Sprite hover = sprite(style.pipAsset(variant));
                    String upAsset = style.pipUpAsset(variant);
                    Sprite up = upAsset != null ? sprite(upAsset) : null;
                    int lit = mix(0xFFFFFF, accent, .25f);
                    float orbit = r * l.pipOrbit() * l.pipRadius();
                    float[] degrees = l.pipDegrees();
                    for (int i = 0; i < degrees.length; i++) {
                        float deg = degrees[i], rad = (float) Math.toRadians(deg);
                        float px = -orbit * (float) Math.sin(rad), py = -orbit * (float) Math.cos(rad);
                        pose.pushMatrix();
                        pose.translate(px, py);
                        pose.rotate(-rad);
                        if (up != null) centred(g, up, 0, 0, l.pipScale(), argb(0xFFFFFF, l.pipAlpha() * l.pipUp()));
                        if (l.pipFlare() > 0) centred(g, hover, 0, 0, l.pipScale(), argb(lit, l.pipAlpha() * l.pipFlare()));
                        pose.popMatrix();
                    }
                }
            }
            extras(g, KillBannerExtras.front(style, variant, kills, l));
            if (mark && l.markSize() > 0) {
                float cy = style.markY(variant) * es + ey;
                mark(g, sprite(MARK_THIN), 0, cy, l.markSize(), l.markColor(), l.markThinAlpha());
                mark(g, sprite(MARK), 0, cy, style.markSize * es, l.markColor(), l.markAlpha());
            }
            if (label && l.labelAlpha() > 0) {
                if (mark) {
                    Sprite hsMark = sprite(HS_MARK);
                    quad(g, hsMark, -hsMark.width() / 2f, style.markY(variant) * es + ey - hsMark.height() / 2f, 1f,
                        argb(KillBannerPlayer.MARK_RED & 0xFFFFFF, l.labelAlpha()));
                }
                label(g, style, variant, 0, style.labelY, l.labelAlpha());
            }
        } finally {
            pose.popMatrix();
        }
    }

    /**
     * The game's FX flipbooks behind the banner's art, {@code seconds} after its FX event, in the skin's colour: on an ace the
     * four X sparks, on every kill the hero flame behind the emblem, from two kills the tier flipbook left (mirrored) and
     * right, on an ace the large sparks over them.
     */
    private static void fx(GuiGraphicsExtractor g, KillBannerStyle style, int variant, int kills, float seconds, int accent) {
        if (kills >= 5) {
            for (int i = 0; i < 4; i++) {
                float sx = i == 0 || i == 3 ? -1 : 1, sy = i < 2 ? -1 : 1, angle = i == 0 ? -45 : i == 1 ? 45 : i == 2 ? 135 : -135;
                cell(g, KillBannerFx.X_SPARKS, seconds, sx * KillBannerFx.X_OFFSET, sy * KillBannerFx.X_OFFSET, KillBannerFx.X_W, KillBannerFx.X_H, angle, false, accent);
            }
        }
        cell(g, KillBannerFx.FLAME, seconds, 0, KillBannerFx.FLAME_Y, KillBannerFx.FLAME_W, KillBannerFx.FLAME_H, 0, false, accent);
        KillBannerFx.Book tier = KillBannerFx.tier(style, variant, kills);
        if (tier != null) {
            cell(g, tier, seconds, -KillBannerFx.TIER_SIZE / 2, 0, KillBannerFx.TIER_SIZE, KillBannerFx.TIER_SIZE, 0, true, accent);
            cell(g, tier, seconds, KillBannerFx.TIER_SIZE / 2, 0, KillBannerFx.TIER_SIZE, KillBannerFx.TIER_SIZE, 0, false, accent);
        }
        if (kills >= 5) cell(g, KillBannerFx.LARGE_SPARKS, seconds, 0, 0, KillBannerFx.LARGE_SIZE, KillBannerFx.LARGE_SIZE, 0, false, accent);
    }

    /** A flipbook's frame at {@code seconds}: its atlas cell stretched into a box (art px) centred at cx, cy, turned by {@code angle} degrees clockwise, mirrored when {@code flip}. */
    private static void cell(GuiGraphicsExtractor g, KillBannerFx.Book book, float seconds, float cx, float cy, float w, float h, float angle, boolean flip, int rgb) {
        if (book == null) return;
        int c = book.cell(seconds);
        if (c < 0) return;
        Sprite atlas = sprite(book.asset());
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(cx, cy);
        if (angle != 0) pose.rotate((float) Math.toRadians(angle));
        pose.scale((flip ? -1 : 1) * w / book.cellW(), h / book.cellH());
        pose.translate(-book.cellW() / 2f, -book.cellH() / 2f);
        g.blit(GuiPipeline.TEXTURED, atlas.id(), 0, 0, (c % book.cols()) * book.cellW(), (c / book.cols()) * book.cellH(),
            book.cellW(), book.cellH(), atlas.width(), atlas.height(), argb(rgb, 1));
        pose.popMatrix();
    }

    /**
     * The HEADSHOT banner as Valorant's old one: the skin's box (105 x 27 px at 1080p, its top labelY under the ring centre)
     * in the skin's colour over the dark backdrop, as the game tints its headshot background, with HEADSHOT in white across it.
     */
    private static void label(GuiGraphicsExtractor g, KillBannerStyle style, int variant, float cx, float top, float alpha) {
        Sprite box = sprite(LABEL_BOX), text = sprite(HEADSHOT);
        float w = 105f, h = 27f; // one box for every skin, as the game's fixed box
        quad(g, box, cx - w / 2, top, w / box.width(), argb(0, .55f * alpha));
        quad(g, box, cx - w / 2, top, w / box.width(), argb(style.headshotBox(variant), KillBannerStyle.HEADSHOT_BOX_ALPHA * alpha));
        float s = h * .5f / text.height();
        quad(g, text, cx - text.width() * s / 2, top + (h - text.height() * s) / 2, s, argb(0xFFFFFF, alpha));
    }

    /** The settings preview: the skin's banners for 1 to 5 kills in turn ({@code clock} seconds), fitted into the box. */
    static void preview(GuiGraphicsExtractor g, KillBannerStyle style, int variant, int x, int y, int w, int h, double clock) {
        int kills = KillBannerPlayer.previewKills(style, clock);
        double age = KillBannerPlayer.previewAge(style, clock), seconds = KillBannerPlayer.previewSeconds(style, kills);
        if (style.isAnimated()) {
            KillBannerStrip strip = style.strip(kills);
            KillBannerPlayer.Frame f = KillBannerPlayer.at(style, strip, age, seconds, false);
            if (f == null) return;
            float k = Math.min(w / (float) strip.width, h / (float) strip.height);
            strip(g, style, variant, kills, strip, f, x + w / 2f + (style.anchorX - strip.width / 2f) * k,
                y + h / 2f + (style.anchorY - strip.height / 2f) * k, k, markOn(), labelOn());
            return;
        }
        KillBannerPlayer.Layers l = KillBannerPlayer.layers(style, kills, age, seconds, true); // the game previews headshots
        if (l == null) return;
        float extent;
        if (style.type == KillBannerStyle.Type.BANNER_SWAP) extent = 1.25f * sprite(style.swapAsset(1)).width();
        else if (style.hasFrame) extent = Math.max(sprite(style.frameAsset(variant)).width(), sprite(style.frameAsset(variant)).height());
        else extent = style.ring * 2.6f;
        still(g, style, variant, kills, l, x + w / 2f, y + h / 2f, Math.min(w, h) * .9f / (extent * KillBannerStyle.ART_SCALE), markOn(), labelOn());
    }

    /** Kill Banner picker art: the skin's settled one-kill frame in a variant, with its emblem and kill mark, cropped and fitted into the box. */
    static void thumb(GuiGraphicsExtractor g, KillBannerStyle style, int variant, int x, int y, int w, int h) {
        now = System.nanoTime();
        if (style.isAnimated()) {
            KillBannerStrip strip = style.strip(1);
            Sprite cell = cached(style.id + "/thumb/" + variant, key -> {
                byte[] rgba = strip.frame(strip.introEnd).clone();
                style.recolor(rgba, variant);
                NativeImage image = new NativeImage(strip.width, strip.height, true);
                write(image, rgba, strip.width, strip.height);
                return register("killbanner/thumb/" + style.id + "_" + variant, image);
            });
            int[] box = BOUNDS.computeIfAbsent(style, s -> bounds(strip.frame(strip.introEnd), strip.width, strip.height));
            float k = Math.min(w / (float) box[2], h / (float) box[3]);
            var pose = g.pose();
            pose.pushMatrix();
            try {
                pose.translate(x + (w - box[2] * k) / 2, y + (h - box[3] * k) / 2);
                pose.scale(k, k);
                pose.translate(-box[0], -box[1]);
                quad(g, cell, 0, 0, 1, -1);
                if (style.heart) iconLayer(g, style, sprite(style.asset("heart.png")), 1, -1);
                mark(g, sprite(MARK), style.anchorX, style.anchorY + style.markY, style.markSize, KillBannerPlayer.MARK_RED, 1);
            } finally {
                pose.popMatrix();
            }
            return;
        }

        if (style.type == KillBannerStyle.Type.BANNER_SWAP) {
            Sprite swap = sprite(style.swapAsset(1));
            float sw = swap.width() * 1.25f, sh = swap.height() * 1.25f;
            float k = Math.min(w / sw, h / sh);
            var pose = g.pose();
            pose.pushMatrix();
            try {
                pose.translate(x + w / 2f, y + h / 2f);
                pose.scale(k, k);
                quad(g, swap, -swap.width() * 1.25f / 2f, -swap.height() * 1.25f / 2f, 1.25f, -1);
            } finally {
                pose.popMatrix();
            }
            return;
        }

        Sprite frame = style.hasFrame ? sprite(style.frameAsset(variant)) : null;
        float bw = frame != null ? frame.width() : style.ring * 2.5f;
        float bh = frame != null ? frame.height() : style.ring * 2.5f;
        float k = Math.min(w / bw, h / bh);
        var pose = g.pose();
        pose.pushMatrix();
        try {
            pose.translate(x + w / 2f, y + h / 2f);
            pose.scale(k, k);
            if (frame != null) quad(g, frame, -frame.width() / 2f, -frame.height() / 2f, 1f, -1);
            if (style.hasRing) {
                Sprite ring = sprite(style.ringAsset(variant));
                quad(g, ring, -ring.width() / 2f, -ring.height() / 2f, 1f, -1);
            }
            if (style.hasEmblem) {
                Sprite emblem = sprite(style.emblemAsset(variant));
                int tint = style.type == KillBannerStyle.Type.PHASEGUARD
                    ? argb(PHASEGUARD_COLORS[Math.max(0, Math.min(3, variant))], 1f)
                    : -1;
                quad(g, emblem, -emblem.width() / 2f, -emblem.height() / 2f, 1f, tint);
            }
            if (style.hasPip) {
                Sprite pip = sprite(style.pipAsset(variant));
                quad(g, pip, -pip.width() / 2f, -style.ring - pip.height() / 2f, 1f, -1);
            }
            mark(g, sprite(MARK), 0, style.markY(variant), style.markSize, KillBannerPlayer.MARK_RED, 1f);
        } finally {
            pose.popMatrix();
        }
    }

    /**
     * Loads the skin's art now (each client tick for the chosen skin), so its first kill does not wait for it and it is kept;
     * Reaver's and Rogue's frames one kill count a tick.
     */
    static void warm(KillBannerStyle style, int variant) {
        now = System.nanoTime();
        sprite(SHADOW);
        sprite(MARK);
        sprite(MARK_THIN);
        if (style.isAnimated()) {
            sprite(style.asset("tint.png"));
            if (style.heart) sprite(style.asset("heart.png"));
            style.strip(1 + (int) (warmed++ % 5));
            return;
        }
        if (style.type == KillBannerStyle.Type.BANNER_SWAP) {
            for (int kills = 1; kills <= 5; kills++) sprite(style.swapAsset(kills));
            return;
        }
        if (style.hasFrame) sprite(style.frameAsset());
        if (style.hasRing) sprite(style.ringAsset());
        if (style.hasEmblem) sprite(style.emblemAsset(variant));
        if (style.hasPip) sprite(style.pipAsset(variant));
    }

    /** Lets go of art not drawn for a minute; looks every ten seconds (each client tick calls it). */
    static void sweep() {
        long time = System.nanoTime();
        if (time - swept < 10_000_000_000L) return;
        swept = time;
        var textures = Minecraft.getInstance().getTextureManager();
        SPRITES.values().removeIf(s -> {
            if (time - s.used < IDLE) return false;
            textures.release(s.id);
            return true;
        });
        // The frame texture, the bounds and the strips (packed frames, inflaters) of a skin not drawn for a minute.
        LIVE.entrySet().removeIf(e -> {
            if (time - e.getValue().used < IDLE) return false;
            textures.release(e.getValue().id);
            if (e.getValue().pixels != null) { e.getValue().pixels.close(); e.getValue().pixels = null; }
            BOUNDS.remove(e.getKey());
            e.getKey().release();
            return true;
        });
    }

    /** x, y, width and height of the frame's visible pixels. */
    private static int[] bounds(byte[] rgba, int w, int h) {
        int minX = w, minY = h, maxX = -1, maxY = -1;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++)
            if ((rgba[(y * w + x) * 4 + 3] & 255) > 24) { minX = Math.min(minX, x); minY = Math.min(minY, y); maxX = Math.max(maxX, x); maxY = Math.max(maxY, y); }
        return maxX < 0 ? new int[] {0, 0, w, h} : new int[] {minX, minY, maxX - minX + 1, maxY - minY + 1};
    }

    private static int argb(int rgb, float alpha) {
        return Math.round(Math.max(0, Math.min(1, alpha)) * 255) << 24 | rgb & 0xFFFFFF;
    }

    private static int grey(float value) {
        int v = Math.round(Math.max(0, Math.min(1, value)) * 255);
        return v << 16 | v << 8 | v;
    }

    private static int mix(int a, int b, float t) {
        float inv = 1 - t;
        int r = Math.round(((a >> 16) & 255) * inv + ((b >> 16) & 255) * t);
        int g = Math.round(((a >> 8) & 255) * inv + ((b >> 8) & 255) * t);
        int bl = Math.round((a & 255) * inv + (b & 255) * t);
        return r << 16 | g << 8 | bl;
    }

    private static int multiply(int a, int b) {
        return ((a >> 16 & 255) * (b >> 16 & 255) / 255) << 16 | ((a >> 8 & 255) * (b >> 8 & 255) / 255) << 8 | (a & 255) * (b & 255) / 255;
    }

    /** The skin's extra sprites (KillBannerExtras), each centred on its place, turned clockwise and tinted. */
    private static void extras(GuiGraphicsExtractor g, List<KillBannerExtras.Quad> quads) {
        var pose = g.pose();
        for (KillBannerExtras.Quad q : quads) {
            Sprite s = sprite(DIR + q.asset());
            pose.pushMatrix();
            pose.translate(q.x(), q.y());
            if (q.degrees() != 0) pose.rotate((float) Math.toRadians(q.degrees()));
            centred(g, s, 0, 0, q.size() / s.width(), argb(q.rgb(), q.alpha()));
            pose.popMatrix();
        }
    }

    private static void quad(GuiGraphicsExtractor g, Sprite s, float x, float y, float scale, int color) {
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(x, y);
        pose.scale(scale, scale);
        g.blit(GuiPipeline.TEXTURED, s.id(), 0, 0, 0, 0, s.width(), s.height(), s.width(), s.height(), color);
        pose.popMatrix();
    }

    /** The sprite centred on x, y. */
    private static void centred(GuiGraphicsExtractor g, Sprite s, float x, float y, float scale, int color) {
        if ((color >>> 24) == 0) return;
        quad(g, s, x - s.width() * scale / 2, y - s.height() * scale / 2, scale, color);
    }


    /** A full-cell layer of the icon, scaled about the ring centre (the icon's centre) as the icon leaves. */
    private static void iconLayer(GuiGraphicsExtractor g, KillBannerStyle style, Sprite s, float scale, int color) {
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(style.anchorX, style.anchorY);
        pose.scale(scale, scale);
        pose.translate(-style.anchorX, -style.anchorY);
        g.blit(GuiPipeline.TEXTURED, s.id(), 0, 0, 0, 0, s.width(), s.height(), s.width(), s.height(), color);
        pose.popMatrix();
    }

    private static void mark(GuiGraphicsExtractor g, Sprite s, float cx, float cy, float size, int color, float alpha) {
        if (alpha <= 0) return;
        quad(g, s, cx - size / 2, cy - size / 2, size / s.width(), argb(color, alpha));
    }

    /** The texture for this key, made once and marked drawn. */
    private static Sprite cached(String key, Function<String, Sprite> make) {
        Sprite sprite = SPRITES.computeIfAbsent(key, make);
        sprite.used = now;
        return sprite;
    }

    private static Sprite sprite(String path) {
        return cached(path, p -> {
            try (InputStream in = KillBannerArt.class.getResourceAsStream(p)) {
                if (in == null) throw new IOException(p + " is missing");
                String name = p.substring(p.indexOf("/killbanner/") + 12).replace(".png", "").replace('/', '_');
                return register("killbanner/" + name, NativeImage.read(in));
            } catch (IOException failure) {
                throw new IllegalStateException("Kill banner art unavailable: " + p, failure);
            }
        });
    }

    /** Reaver's settled icon or the rest of its banner, recoloured, for the drawn way out. */
    private static Sprite exitLayer(KillBannerStyle style, int kills, int variant, KillBannerStrip strip, boolean icon) {
        String key = style.id + "/k" + Math.min(5, kills) + "/" + variant + (icon ? "/icon" : "/rest");
        return cached(key, k -> {
            try {
                NativeImage image = NativeImage.read(icon ? strip.exitIcon : strip.exitRest);
                int w = image.getWidth(), h = image.getHeight();
                byte[] rgba = new byte[w * h * 4];
                for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                    int c = image.getPixel(x, y), o = (y * w + x) * 4;
                    rgba[o] = (byte) (c >> 16); rgba[o + 1] = (byte) (c >> 8); rgba[o + 2] = (byte) c; rgba[o + 3] = (byte) (c >>> 24);
                }
                style.recolor(rgba, variant);
                write(image, rgba, w, h);
                return register("killbanner/exit/" + key.replace('/', '_'), image);
            } catch (IOException failure) {
                throw new IllegalStateException("Kill banner way-out art unavailable: " + key, failure);
            }
        });
    }

    /** The style's frame texture, rewritten when the frame, the strip or the variant changes. */
    private static Identifier frame(KillBannerStyle style, int variant, KillBannerStrip strip, int index) {
        Live live = LIVE.computeIfAbsent(style, s -> new Live());
        live.used = now;
        if (live.resources == null) { // one cell size a style
            live.copy = new byte[strip.width * strip.height * 4];
            live.pixels = new NativeImage(strip.width, strip.height, true);
            live.id = Identifier.fromNamespaceAndPath("theladscore", "killbanner/frame_" + style.id);
            live.resources = linear(live.pixels);
            Minecraft.getInstance().getTextureManager().registerProvider(live.id, new ExternalTextureProvider(live.resources));
            live.frame = -1;
        }
        if (live.strip != strip || live.frame != index || live.variant != variant) {
            System.arraycopy(strip.frame(index), 0, live.copy, 0, live.copy.length);
            style.recolor(live.copy, variant);
            write(live.pixels, live.copy, strip.width, strip.height);
            live.pixels.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), live.resources.texture());
            live.strip = strip;
            live.frame = index;
            live.variant = variant;
        }
        return live.id;
    }

    private static void write(NativeImage image, byte[] rgba, int w, int h) {
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int o = (y * w + x) * 4;
            image.setPixel(x, y, (rgba[o + 3] & 255) << 24 | (rgba[o] & 255) << 16 | (rgba[o + 1] & 255) << 8 | rgba[o + 2] & 255);
        }
    }

    private static Sprite register(String path, NativeImage image) {
        Identifier id = Identifier.fromNamespaceAndPath("theladscore", path);
        int w = image.getWidth(), h = image.getHeight();
        TextureResources res = linear(image);
        image.close();
        Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(res));
        return new Sprite(id, w, h);
    }

    /** Linearly sampled: the banner is drawn at fractional scales. */
    private static TextureResources linear(NativeImage image) {
        return TextureResources.from2dImage(() -> "Lads kill banner", image, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
    }
}
