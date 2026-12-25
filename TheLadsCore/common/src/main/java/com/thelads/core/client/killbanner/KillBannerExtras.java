package com.thelads.core.client.killbanner;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The particles some skins add over their layers: Ayakashi's fox tails (one a kill) and blood drops, Bubblegum Deathwish's
 * paint splatter and kill flash, Champions' glow and shards. Pure maths on the banner's moment ({@link KillBannerPlayer.Layers}); every
 * "random" value is a hash of the particle's index, so particles hold still from frame to frame. The adapters draw it.
 */
public final class KillBannerExtras {
    /** One tinted sprite: centred at x,y (art px from the ring centre, y down), {@code size} art px wide (height keeps the sprite's aspect), turned {@code degrees} clockwise. */
    public record Quad(String asset, float x, float y, float size, float degrees, int rgb, float alpha) {}

    private static final String DROP = "fx/x_drop.png", SPLAT = "fx/x_splat.png", SHARD = "fx/x_shard.png", GLOW = "fx/x_glow.png",
        TAIL = "ayakashi/tail.png", TAIL_TIP = "ayakashi/tail_tip.png";

    private KillBannerExtras() {}

    /** Drawn right after the fx flipbooks, under frame, ring and emblem. */
    public static List<Quad> behind(KillBannerStyle style, int variant, int kills, KillBannerPlayer.Layers l) {
        float t = l.fx(), fade = l.emblemAlpha();
        if (t < 0 || fade <= .01f) return Collections.emptyList();
        int k = Math.max(1, Math.min(5, kills));
        switch (style) {
            case AYAKASHI: return blood(style, variant, k, t, fade);
            case BUBBLEGUMDEATHWISH:
            case BUBBLEGUMDEATHWISH2:
            case BUBBLEGUMDEATHWISH3:
            case BUBBLEGUMDEATHWISH4: return splatter(style, variant, k, t, fade);
            case CHAMPIONS2021:
            case CHAMPIONS2022:
            case CHAMPIONS2023:
            case CHAMPIONS2024:
            case CHAMPIONS2025: return glow(style, variant, k, t, fade);
            default: return Collections.emptyList();
        }
    }

    /** Drawn after the pips, before the kill mark. */
    public static List<Quad> front(KillBannerStyle style, int variant, int kills, KillBannerPlayer.Layers l) {
        float t = l.fx(), fade = l.emblemAlpha();
        if (t < 0 || fade <= .01f) return Collections.emptyList();
        int k = Math.max(1, Math.min(5, kills));
        switch (style) {
            case AYAKASHI: return tails(style, variant, k, t, fade);
            case BUBBLEGUMDEATHWISH:
            case BUBBLEGUMDEATHWISH2:
            case BUBBLEGUMDEATHWISH3:
            case BUBBLEGUMDEATHWISH4: return flash(style, variant, t, fade, l);
            case CHAMPIONS2021:
            case CHAMPIONS2022:
            case CHAMPIONS2023:
            case CHAMPIONS2024:
            case CHAMPIONS2025: return shards(style, variant, k, t, fade);
            default: return Collections.emptyList();
        }
    }

    /** A fox tail a kill, fanned over the top, popping in from the middle outwards: the body in white, its tip in the skin's colour. */
    private static List<Quad> tails(KillBannerStyle style, int variant, int k, float t, float fade) {
        List<Quad> out = new ArrayList<>(k * 2);
        float r = style.ring;
        int accent = style.accent(variant);
        for (int i = 0; i < k; i++) {
            float off = i - (k - 1) / 2f;
            float u = (t - .03f * (int) Math.abs(off)) / .2f;
            if (u <= 0) continue;
            float scale = u >= 1 ? 1 : u < .6f ? 1.18f * easeOut(u / .6f) : 1.18f - .18f * KillBannerPlayer.smooth(.6f, 1, u);
            float degrees = off * 38, rad = (float) Math.toRadians(degrees);
            float x = (float) Math.sin(rad) * r * 1.22f, y = -(float) Math.cos(rad) * r * 1.22f;
            add(out, TAIL, x, y, r * .72f * scale, degrees, 0xFFFFFF, fade);
            add(out, TAIL_TIP, x, y, r * .72f * scale, degrees, accent, fade);
        }
        return out;
    }

    /** Blood drops around the lower half and the sides, drifting down for a second. */
    private static List<Quad> blood(KillBannerStyle style, int variant, int k, float t, float fade) {
        int count = 5 + 4 * k, dark = shade(style.accent(variant), .75f);
        List<Quad> out = new ArrayList<>(count);
        float r = style.ring;
        for (int i = 0; i < count; i++) {
            float age = t - .25f * hash(i, 1);
            if (age < 0) continue;
            float rad = (float) Math.toRadians(180 + (hash(i, 2) * 2 - 1) * 125);
            float d = r * (.95f + .75f * hash(i, 3));
            add(out, DROP, (float) Math.sin(rad) * d, -(float) Math.cos(rad) * d + 10 * Math.min(age, 1),
                3 + 6 * hash(i, 4), 0, dark, .85f * fade);
        }
        return out;
    }

    /** A dark disc, and paint bursting out of it to the sides and below: more of it for each kill. */
    private static List<Quad> splatter(KillBannerStyle style, int variant, int k, float t, float fade) {
        int count = 12 * k, accent = style.accent(variant);
        List<Quad> out = new ArrayList<>(count + 1);
        float r = style.ring;
        add(out, GLOW, 0, 0, r * 2.5f, 0, 0, .5f * fade * KillBannerPlayer.smooth(0, .1f, t));
        float burst = easeOut(t / .28f);
        for (int i = 0; i < count; i++) {
            float side = hash(i, 1), spread = hash(i, 2) * 2 - 1;
            float rad = (float) Math.toRadians(side < .4f ? 90 + 45 * spread : side < .8f ? 270 + 45 * spread : 180 + 40 * spread);
            float far = hash(i, 3), d = r * (.7f + (.3f + .75f * far) * burst);
            add(out, hash(i, 4) < .2f ? DROP : SPLAT, (float) Math.sin(rad) * d, -(float) Math.cos(rad) * d,
                9 + 15 * (1 - .7f * far) * (.5f + .5f * hash(i, 5)), 360 * hash(i, 6), shade(accent, .85f + .3f * hash(i, 7)), .9f * fade);
        }
        return out;
    }

    /** The emblem flashing in the skin's colour as the mark lands: up in 0.1 s, gone by 0.3 s. */
    private static List<Quad> flash(KillBannerStyle style, int variant, float t, float fade, KillBannerPlayer.Layers l) {
        float a = t < .1f ? t / .1f : 1 - (t - .1f) / .2f;
        if (a <= 0) return Collections.emptyList();
        List<Quad> out = new ArrayList<>(2);
        int pink = KillBannerPlayer.mix(style.accent(variant), 0xFFFFFF, .5f);
        float scale = l.emblemScale() * l.emblemFlick();
        String emblem = style.emblemAsset(variant).substring("/assets/theladscore/killbanner/".length());
        add(out, emblem, 0, l.emblemY(), 180 * scale, 0, pink, .9f * a * fade);
        add(out, GLOW, 0, l.emblemY(), style.ring * 2 * scale, 0, pink, .45f * a * fade);
        return out;
    }

    /** A warm glow behind the badge, bigger and brighter each kill, flaring as the mark lands. */
    private static List<Quad> glow(KillBannerStyle style, int variant, int k, float t, float fade) {
        float pulse = t < .08f ? 1.5f * t / .08f : 1.5f - .5f * easeOut((t - .08f) / .42f);
        // Champions 2024's five-kill art is lit already, and the game shows next to no halo round it.
        float dim = style == KillBannerStyle.CHAMPIONS2024 && k == 5 ? .35f : 1;
        List<Quad> out = new ArrayList<>(1);
        add(out, GLOW, 0, 0, style.ring * (2.8f + .4f * k), 0,
            KillBannerPlayer.mix(style.accent(variant), 0xFFE9B0, .6f), (.1f + .08f * k) * dim * pulse * fade);
        return out;
    }

    /** Gold shards flying out of the badge, spinning, gone after 1.3 s. */
    private static List<Quad> shards(KillBannerStyle style, int variant, int k, float t, float fade) {
        float alpha = (1 - Math.max(0, Math.min(1, (t - .6f) / .7f))) * fade;
        if (alpha <= .01f) return Collections.emptyList();
        int count = 6 + 5 * k, accent = style.accent(variant);
        List<Quad> out = new ArrayList<>(count);
        float r = style.ring, burst = easeOut(t / .55f);
        for (int i = 0; i < count; i++) {
            // The golden angle keeps any count of them spread all round.
            float rad = (float) Math.toRadians(i * 137.508f + 30 * hash(i, 1));
            float d = r * (.6f + (.7f + hash(i, 2)) * burst);
            float spin = (hash(i, 3) < .5f ? -1 : 1) * (180 + 360 * hash(i, 4));
            add(out, SHARD, (float) Math.sin(rad) * d, -(float) Math.cos(rad) * d, 5 + 6 * hash(i, 5),
                360 * hash(i, 6) + spin * t, i % 3 == 0 ? 0xFFC24A : i % 3 == 1 ? 0xFFF3D6 : accent, alpha);
        }
        return out;
    }

    private static void add(List<Quad> out, String asset, float x, float y, float size, float degrees, int rgb, float alpha) {
        if (alpha > .01f && size > 0) out.add(new Quad(asset, x, y, size, degrees, rgb, Math.min(1, alpha)));
    }

    /** Cubic ease-out of {@code u}, held to 0..1. */
    private static float easeOut(float u) {
        float left = 1 - Math.max(0, Math.min(1, u));
        return 1 - left * left * left;
    }

    private static int shade(int rgb, float by) {
        int r = Math.min(255, Math.round((rgb >> 16 & 255) * by)), g = Math.min(255, Math.round((rgb >> 8 & 255) * by));
        return r << 16 | g << 8 | Math.min(255, Math.round((rgb & 255) * by));
    }

    /** A fixed number in [0, 1) for a particle's index and the property asked (salt). */
    private static float hash(int index, int salt) {
        int h = index * 0x9E3779B1 + salt * 0x85EBCA77;
        h = (h ^ h >>> 16) * 0x7FEB352D;
        h = (h ^ h >>> 15) * 0x846CA68B;
        return ((h ^ h >>> 16) >>> 8) / (float) (1 << 24);
    }
}
