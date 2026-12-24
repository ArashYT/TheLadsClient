package com.thelads.core.client.cosmetics.anim;

import com.thelads.core.client.cosmetics.anim.Emote.Ease;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.thelads.core.client.cosmetics.anim.Emote.*;

/** The built-in emotes, in wheel order (the default wheel is the first SLOTS of them). */
public final class EmoteLibrary {
    public static final String GROOVE = "lads:groove";
    public static final String WAVE = "lads:wave";
    public static final String CLAP = "lads:clap";
    public static final String FLOSS = "lads:floss";
    public static final String CHEER = "lads:cheer";
    public static final String BOW = "lads:bow";
    public static final String FACEPALM = "lads:facepalm";
    public static final String SALUTE = "lads:salute";
    public static final String SHRUG = "lads:shrug";
    public static final String DAB = "lads:dab";
    public static final String TAUNT = "lads:taunt";
    public static final String TWERK = "lads:twerk";
    /** The emote wheel's slot count (the player fills them in the Cosmetics screen: CosmeticsModule.slots). */
    public static final int SLOTS = 8;
    private static final Map<String, Emote> BY_ID = new LinkedHashMap<>();

    static {
        add(groove());
        add(wave());
        add(clap());
        add(floss());
        add(cheer());
        add(bow());
        add(facepalm());
        add(salute());
        add(shrug());
        add(dab());
        add(taunt());
        add(twerk());
    }

    private EmoteLibrary() {}

    private static void add(Emote emote) { BY_ID.put(emote.id, emote); }

    public static Emote get(String id) { return id == null ? null : BY_ID.get(id); }

    /** Every emote id, in library order. */
    public static List<String> ids() { return new ArrayList<>(BY_ID.keySet()); }

    /**
     * Groove: a 4-beat step-touch at 115 BPM. Step right on 1, touch on 2, step left on 3, touch on 4; the knees dip on every beat
     * (both legs swing a little forward, the ground lock lowers the body), the hips sway and twist toward the step, the arms pump up in
     * front of the chest one after the other and the head nods on the beat.
     */
    static Emote groove() {
        Emote.Builder b = new Emote.Builder(GROOVE, "Groove", 115, 4).groundLock();
        // Hips: tilt and twist toward the stepping side, lean into each dip; the whole body shifts with the weight.
        b.track(ch(BODY, RZ), 0, 5, 1, 4, 2, -5, 3, -4);
        b.track(ch(BODY, RY), 0, 8, 1, 5, 2, -8, 3, -5);
        b.track(ch(BODY, RX), 0, 6, .5f, 1.5f, 1, 6, 1.5f, 1.5f, 2, 6, 2.5f, 1.5f, 3, 6, 3.5f, 1.5f);
        b.track(ROOT, 0, -1.1f, 1, -1.3f, 2, 1.1f, 3, 1.3f);
        b.track(ROOT + 1, 0, .9f, .5f, -.3f, 1, .9f, 1.5f, -.3f, 2, .9f, 2.5f, -.3f, 3, .9f, 3.5f, -.3f); // the bounce: down on the beat
        // Head: nods down on the beat, stays level against the hip tilt and twist.
        b.track(ch(HEAD, RX), 0, 9, .5f, -4, 1, 9, 1.5f, -4, 2, 9, 2.5f, -4, 3, 9, 3.5f, -4);
        b.track(ch(HEAD, RZ), 0, -4, 1, -3, 2, 4, 3, 3);
        b.track(ch(HEAD, RY), 0, -5, 1, -3, 2, 5, 3, 3);
        // Arms: one pumps up in front of the chest on each beat (fast up into the beat, easing back down).
        pump(b, RIGHT_ARM, 0, -1);
        pump(b, LEFT_ARM, 1, 1);
        // Legs: both swing a little forward on each beat (the dip); the stepping leg kicks out sideways before landing.
        for (int leg = RIGHT_LEG; leg <= LEFT_LEG; leg++)
            b.track(ch(leg, RX), 0, -11, .5f, -2, 1, -11, 1.5f, -2, 2, -11, 2.5f, -2, 3, -11, 3.5f, -2);
        b.track(ch(RIGHT_LEG, RZ), 3.5f, 17, 0, 6, 1, 3, 2, 1, 2.5f, -1, 3, -2);
        b.track(ch(LEFT_LEG, RZ), 1.5f, -17, 2, -6, 3, -3, 0, -1, .5f, 1, 1, 2);
        return b.build();
    }

    /**
     * Wave: a big friendly overhead wave at 130 BPM, one swing per beat. The weight is on the left leg with the body leaning away
     * from the waving arm, the head tilts into it, each end of a swing has a little knee bounce and the free arm swings out for
     * balance, a moment behind.
     */
    static Emote wave() {
        Emote.Builder b = new Emote.Builder(WAVE, "Wave", 130, 4).groundLock().plant();
        for (int k = 0; k < 4; k++) {
            float side = k % 2 == 0 ? 1 : -1; // 1: the hand is out to the side, -1: in over the head
            // The arm: swung from the shoulder, the yaw a quarter beat behind the roll so the hand draws an arc.
            b.key(ch(RIGHT_ARM, RZ), k, side > 0 ? 108 : 168, Ease.EASE);
            b.key(ch(RIGHT_ARM, RY), k + .25f, 22 * side, Ease.SMOOTH);
            b.key(ch(RIGHT_ARM, RX), k + .25f, -16 - 8 * side, Ease.SMOOTH);
            b.key(ch(LEFT_ARM, RZ), k + .2f, -24 - 12 * side, Ease.SMOOTH);
            b.key(ch(LEFT_ARM, RX), k + .2f, 4 - 8 * side, Ease.SMOOTH);
            b.key(ch(BODY, RZ), k + .1f, 7 - 3 * side, Ease.SMOOTH);
            b.key(ch(BODY, RY), k + .1f, 7 * side, Ease.SMOOTH);
            b.key(ch(HEAD, RZ), k + .2f, -15 - 2 * side, Ease.SMOOTH);
            b.key(ch(HEAD, RY), k + .2f, -3 * side, Ease.SMOOTH);
            b.key(ch(HEAD, RX), k + .2f, -5, Ease.SMOOTH).key(ch(HEAD, RX), k + .7f, 1, Ease.SMOOTH);
            stand(b, k, Ease.EASE, 1.9f + .7f * side, 1.5f, 6);    // the bounce: down at the end of the swing,
            stand(b, k + .5f, Ease.EASE, 1.9f, 0, 6);             // up through the middle of it
        }
        b.track(ch(RIGHT_ARM, X), 0, -1);
        b.jiggle(ch(RIGHT_ARM, RZ), 4.2f, .18f, .02f, 6, 1.02f, -6, 2.02f, 6, 3.02f, -6);
        b.nudge(ch(RIGHT_ARM, X), 2, -.4f, .75f); // the raised arm stays clear of the head
        b.nudge(ch(RIGHT_ARM, X), 0, -.4f, .5f);
        return b.build();
    }

    /**
     * Clap: excited applause at 132 BPM, two claps a beat. The hands meet at the middle of the chest, the knees bounce and the body
     * rocks from foot to foot, the head nods, and every fourth clap is a big one: arms wide, then a lean into it.
     */
    static Emote clap() {
        Emote.Builder b = new Emote.Builder(CLAP, "Clap", 132, 4).groundLock().plant();
        for (int i = 0; i < 8; i++) {
            boolean big = i % 4 == 3;
            float open = .5f * i, hit = open + .25f, rock = (i / 2) % 2 == 0 ? 1 : -1;
            arms(b, open, Ease.IN, big ? -104 : -80, big ? 28 : 14, big ? 10 : 4);       // apart, gathering speed into the clap
            arms(b, hit, Ease.OUT, big ? -82 : -84, -28, 0);                          // the hands touch and bounce off
            b.key(ch(BODY, RX), open, big ? -7 : 1, Ease.IN).key(ch(BODY, RX), hit, big ? 17 : 6, Ease.OUT);
            b.key(ch(HEAD, RX), open + .06f, big ? -12 : -6, Ease.EASE).key(ch(HEAD, RX), hit + .08f, big ? 6 : 8, Ease.EASE);
            stand(b, open, Ease.IN, 1.1f * rock * (i % 2 == 0 ? .4f : 1), 0, 7);
            stand(b, hit, Ease.OUT, 1.1f * rock, big ? 2.2f : 1.3f, 7);
        }
        b.track(ch(BODY, RZ), .25f, -5, 1.25f, 5, 2.25f, -5, 3.25f, 5);
        b.track(ch(HEAD, RZ), .4f, 9, 1.4f, -9, 2.4f, 9, 3.4f, -9);
        b.jiggle(ch(HEAD, RX), 4.5f, .2f, 1.75f, 9, 3.75f, 9);
        return b.build();
    }

    /**
     * Floss at 150 BPM, 4 swings: the hips snap to one side while both straight arms, down and out, snap to the other, a short
     * hold, and back. One arm passes in front of the hips and the other behind, and the front arm swaps every second swing.
     */
    static Emote floss() {
        Emote.Builder b = new Emote.Builder(FLOSS, "Floss", 150, 4).groundLock().plant();
        for (int k = 0; k < 4; k++) {
            float to = k % 2 == 0 ? 1 : -1; // the side both fists are on: +1 the player's left
            float lean = 6 * to;            // the chest follows the fists while the hips snap the other way
            for (float t : new float[] {k + .02f, k + .66f}) {
                // Straight arms, 35 degrees off the vertical; the torso's roll is taken off so that is what is seen.
                b.key(ch(RIGHT_ARM, RZ), t, -35 * to - lean, Ease.EASE).key(ch(LEFT_ARM, RZ), t, -35 * to - lean, Ease.EASE);
                b.key(ch(BODY, RZ), t, lean, Ease.EASE).key(ch(BODY, RY), t, -4 * to, Ease.EASE);
                b.key(ch(HEAD, RZ), t, -lean, Ease.EASE).key(ch(HEAD, RY), t, 4 * to, Ease.EASE);
                stand(b, t, Ease.EASE, -2.6f * to, .9f, 11);
            }
            stand(b, k + .83f, Ease.EASE, 0, 1.9f, 11);
        }
        // One fist passes in front of the hips and the other behind the butt, changing over every second swing. Each arm
        // changes depth only while it is out on its own side, clear of the body: beat, +1 behind / -1 in front.
        float[][] right = {{.02f, -1}, {1.55f, -1}, {1.8f, 1}, {3.55f, 1}, {3.8f, -1}};
        float[][] left = {{.06f, 1}, {1.82f, 1}, {2.08f, -1}, {3.82f, -1}};
        for (int a = RIGHT_ARM; a <= LEFT_ARM; a++) {
            for (float[] d : a == RIGHT_ARM ? right : left) {
                b.key(ch(a, RX), d[0], 22 * d[1], Ease.EASE).key(ch(a, Z), d[0], 3 * d[1], Ease.EASE);
            }
            b.key(ch(a, X), 0, a == RIGHT_ARM ? -.5f : .5f, Ease.EASE);
            b.key(ch(a, Y), 0, 2, Ease.EASE); // long arms: the fists pass at the hips
        }
        b.key(ch(BODY, RX), 0, 4, Ease.EASE);
        b.track(ch(HEAD, RX), Ease.EASE, 0, -2, .5f, 2, 1, -2, 1.5f, 2, 2, -2, 2.5f, 2, 3, -2, 3.5f, 2);
        return b.build();
    }

    /**
     * Cheer at 120 BPM: a jump for joy. Crouch with the arms swung back, spring off the ground with the arms thrown up in a V and
     * the legs apart, land in a squash, two fist pumps, and down into the next crouch.
     */
    static Emote cheer() {
        Emote.Builder b = new Emote.Builder(CHEER, "Cheer", 120, 4).groundLock().plant();
        // Arms: rx, roll out from the side (mirrored).
        arms(b, 0, Ease.EASE, -28, 0, 55);
        arms(b, .65f, Ease.EASE, 52, 0, 16);           // wound back
        arms(b, 1.12f, Ease.EASE, -8, 0, 163);         // thrown up, past the V
        arms(b, 1.4f, Ease.EASE, -6, 0, 142);
        arms(b, 1.75f, Ease.EASE, -8, 0, 156);
        arms(b, 2.05f, Ease.EASE, -62, 0, 34);         // landing brings them down in front
        arms(b, 2.45f, Ease.EASE, -10, 0, 156);        // pump
        arms(b, 2.85f, Ease.EASE, -45, -14, 100);
        arms(b, 3.25f, Ease.EASE, -10, 0, 158);        // pump
        arms(b, 3.55f, Ease.EASE, -20, 0, 132);
        b.track(ch(BODY, RX), Ease.EASE, 0, 4, .65f, 24, 1, -6, 1.35f, -9, 1.7f, -2, 2, 6, 2.45f, -5, 2.85f, 8, 3.25f, -5, 3.6f, 3);
        b.track(ch(HEAD, RX), Ease.EASE, 0, 0, .7f, 4, 1.2f, -30, 1.6f, -18, 2.05f, 4, 2.5f, -24, 2.9f, -8, 3.3f, -24, 3.7f, -6);
        b.track(ch(HEAD, RZ), Ease.EASE, 0, 0, 2.45f, -9, 3.25f, 9);
        b.track(ch(BODY, RZ), Ease.EASE, 0, 0, 2.45f, -4, 3.25f, 4);
        // Legs: knees give (shortened and swung), straighten for the leap, star in the air, soak up the landing.
        float[][] legs = {{0, -8, .5f, 8}, {.65f, -34, 2.4f, 10}, {.95f, 0, 0, 3}, {1.38f, -6, 1, 26}, {1.75f, 0, 0, 8},
            {2, -34, 3.2f, 13}, {2.45f, -4, 0, 9}, {2.85f, -18, 1.4f, 9}, {3.25f, -4, 0, 9}, {3.65f, -14, 1, 8}};
        for (float[] l : legs) {
            stand(b, l[0], Ease.EASE, 0, l[2], l[3]);
            both(b, ch(RIGHT_LEG, RX), l[0], l[1], Ease.EASE);
        }
        // The flight: fast off the ground, hanging at the top, fast down.
        b.key(ROOT + 1, 0, 0, Ease.LINEAR).key(ROOT + 1, .85f, 0, Ease.OUT).key(ROOT + 1, 1.38f, -9, Ease.IN)
            .key(ROOT + 1, 1.88f, 0, Ease.LINEAR);
        b.jiggle(ch(HEAD, RX), 4.5f, .18f, 1.9f, 10);
        clear(b, false, new float[][] {
            {ch(RIGHT_ARM, RX), 1.92f, 18.7f, .75f}, {ch(RIGHT_ARM, RZ), 1.92f, -28.9f, .75f},
            {ch(RIGHT_ARM, RX), 2.26f, 15.9f, .45f}, {ch(RIGHT_ARM, RZ), 2.26f, -13.5f, .45f},
            {ch(LEFT_ARM, RX), 1.1f, -31, .25f}, {ch(LEFT_ARM, RY), 1.1f, 18.2f, .25f},
            {ch(LEFT_ARM, RY), 3.24f, -3.4f, .75f}, {ch(LEFT_ARM, X), 3.24f, 1.1f, .75f},
            {ch(LEFT_ARM, RX), 3.79f, 9.3f, .25f}, {ch(LEFT_ARM, RZ), 3.79f, 16.6f, .25f}});
        b.nudge(ch(RIGHT_ARM, X), 2.3f, -.7f, .6f);
        b.nudge(ch(RIGHT_ARM, X), .87f, -.6f, .4f).nudge(ch(LEFT_ARM, X), .87f, .4f, .4f);
        return b.build();
    }

    /**
     * Bow at 100 BPM over 6 beats: a theatrical one. The chest lifts and the right arm sweeps out wide, the right foot goes
     * back, the body drops as the torso folds deep with that arm coming across and the other held out wide (the head arrives
     * late), a hold that breathes, then up, a little past upright, and settle.
     */
    static Emote bow() {
        Emote.Builder b = new Emote.Builder(BOW, "Bow", 100, 6).groundLock().plant();
        float[][] torso = {{0, 0}, {.8f, -10}, {1.9f, 68}, {2.3f, 61}, {3, 66}, {3.6f, 62}, {4.6f, -10}, {5.2f, 3}};
        for (float[] t : torso) b.key(ch(BODY, RX), t[0], t[1], Ease.EASE);
        // Arms as they look (the builder adds the torso's pitch to them, so it is taken off here): beat, torso, rx, ry, rz.
        // The courtly sweep: the right hand comes round across the waist, the left arm stays flung wide to the side.
        float[][] right = {{0, 0, 0, 0, 6}, {.85f, -10, -20, 10, 112}, {1.35f, 23, -55, -10, 45}, {1.9f, 68, -35, 0, -30},
            {2.3f, 61, -32, 0, -26}, {3, 66, -36, 0, -30}, {3.6f, 62, -32, 0, -26}, {4.15f, 26, -25, 0, 45}, {4.6f, -10, -5, 0, 35},
            {5.2f, 3, 0, 0, 3}};
        float[][] left = {{0, 0, 0, 0, -6}, {.85f, -10, 10, 0, -45}, {1.35f, 23, 20, 0, -75}, {1.9f, 68, 25, 0, -92},
            {2.3f, 61, 22, 0, -86}, {3, 66, 25, 0, -94}, {3.6f, 62, 22, 0, -86}, {4.6f, -10, 8, 0, -30}, {5.2f, 3, -3, 0, -3}};
        for (float[] a : right) pose(b, RIGHT_ARM, a[0], a[2] - a[1], a[3], a[4], Ease.EASE);
        for (float[] a : left) pose(b, LEFT_ARM, a[0], a[2] - a[1], a[3], a[4], Ease.EASE);
        // The head trails the torso going down and coming up.
        b.track(ch(HEAD, RX), Ease.EASE, 0, 0, .95f, -10, 1.6f, -34, 2.25f, 8, 2.7f, -4, 3.15f, 6, 3.9f, 14, 4.85f, -12, 5.45f, 3);
        b.track(ch(HEAD, RZ), Ease.EASE, 0, 0, .9f, 9, 2, 0);
        b.track(ch(BODY, RY), Ease.EASE, 0, 0, .85f, 14, 2, -6, 4.2f, -4, 5, 0);
        // The right foot steps back; the knees soften into the fold.
        float[][] legs = {{0, 0, 0, 0}, {.85f, 20, -3, .5f}, {1.9f, 42, -10, 2.4f}, {3, 43, -12, 2.9f}, {3.6f, 42, -10, 2.4f},
            {4.6f, 3, 0, 0}, {5.2f, 0, -5, .7f}};
        for (float[] l : legs) {
            b.key(ch(RIGHT_LEG, RX), l[0], l[1], Ease.EASE).key(ch(LEFT_LEG, RX), l[0], l[2], Ease.EASE);
            stand(b, l[0], Ease.EASE, 0, l[3], 9);
        }
        b.jiggle(ch(HEAD, RX), 3.5f, .2f, 4.6f, -6);
        clear(b, false, new float[][] {
            {ch(RIGHT_ARM, RX), .58f, 2.1f, .25f}, {ch(RIGHT_ARM, RZ), .58f, -12.8f, .25f},
            {ch(RIGHT_ARM, RZ), 1.08f, 16.4f, .25f}, {ch(RIGHT_ARM, RX), 1.14f, -10, .25f},
            {ch(RIGHT_ARM, RY), 1.14f, 3.2f, .25f}, {ch(RIGHT_ARM, RZ), 1.14f, -14.2f, .25f},
            {ch(RIGHT_ARM, RY), 3.06f, 8.4f, .25f}, {ch(RIGHT_ARM, RZ), 3.06f, 2.8f, .25f},
            {ch(LEFT_ARM, RX), 1.56f, -17.2f, .45f}, {ch(LEFT_ARM, RZ), 1.56f, 15.9f, .45f}});
        return b.build();
    }

    /**
     * Facepalm at 90 BPM over 6 beats: a look to the sky, the hand swings up and slaps the face (the head and torso recoil), then the
     * slump: a slow shake of the head in the hand, a big sigh, the hand drags down, the arm drops.
     */
    static Emote facepalm() {
        Emote.Builder b = new Emote.Builder(FACEPALM, "Facepalm", 90, 6).groundLock().plant();
        float[][] torso = {{0, 3}, {.6f, -8}, {1, 2}, {1.3f, -6}, {2, 17}, {3.6f, 19}, {4.15f, 3}, {4.8f, 20}, {5.5f, 8}};
        for (float[] t : torso) b.key(ch(BODY, RX), t[0], t[1], Ease.EASE);
        // The right hand: hanging, drawn back, slapped onto the face, riding the shake and the sigh, dragged down. As seen; the
        // torso's pitch is taken off below. The pivot moves with it so the palm lies on the face wherever the head is.
        // beat, torso, rx, ry, rz, pivot x, y, z.
        float[][] hand = {{0, 3, 0, 0, 5, 0, 0, 0}, {.55f, -8, 30, 0, 28, 0, 0, 0}, {.8f, -3, 13, -14, -11, -.4f, 0, 0}, {1, 2, -68, -83, -79, -1.5f, 1.6f, -4.1f},
            {1.4f, -4.5f, -71, -89, -79, -1.6f, 1.3f, -3.8f}, {2, 17, -61, -59, -67, -1.9f, 1.5f, -3.7f},
            {2.35f, 17.5f, -52, -59, -67, -1.6f, 1.5f, -3.7f}, {2.95f, 18, -74, -52, -68, -3, 2, -1.4f},
            {3.5f, 19, -51, -49, -77, -1.9f, 2, -2.7f}, {4.15f, 3, -70, -78, -74, -1.9f, .8f, -3.6f},
            {4.8f, 20, -67, -55, -54, -2.7f, 2, -3.2f}, {5.35f, 10, -40, -20, 4, 0, 0, 0}};
        for (float[] a : hand) {
            Ease in = a[0] == .55f ? Ease.IN : Ease.EASE;
            b.key(ch(RIGHT_ARM, RX), a[0], a[2] - a[1], in).key(ch(RIGHT_ARM, RY), a[0], a[3], in);
            b.key(ch(RIGHT_ARM, RZ), a[0], a[4], Ease.EASE).key(ch(RIGHT_ARM, X), a[0], a[5], Ease.EASE);
            b.key(ch(RIGHT_ARM, Y), a[0], a[6], Ease.EASE).key(ch(RIGHT_ARM, Z), a[0], a[7], Ease.EASE);
        }
        b.track(ch(LEFT_ARM, RX), Ease.EASE, 0, -3, .6f, 14, 1.2f, -20, 2.1f, -14, 3, -8, 4.15f, 12, 4.8f, -18, 5.5f, -8);
        b.track(ch(LEFT_ARM, RZ), Ease.EASE, 0, -5, .6f, -30, 1.3f, -16, 2.2f, -4, 4.15f, -14, 4.8f, -3);
        b.track(ch(LEFT_ARM, Y), Ease.EASE, 0, 0, 3.6f, .5f, 4.15f, -1.3f, 4.8f, .8f, 5.5f, 0);
        b.track(ch(HEAD, RX), Ease.EASE, 0, 0, .65f, -22, 1, -2, 1.45f, -6, 2.1f, 20, 3.6f, 20, 4.15f, -4, 4.8f, 27, 5.5f, 8);
        b.track(ch(HEAD, RY), Ease.EASE, 1.8f, 0, 2.35f, -22, 2.95f, 22, 3.5f, -17, 4, 0);
        b.track(ch(HEAD, RZ), Ease.EASE, 0, 0, .65f, 10, 1.1f, -6, 2.35f, -7, 2.95f, 7, 3.5f, -5, 4.8f, -4, 5.5f, 0);
        float[][] knees = {{0, 0}, {.6f, 0}, {1.1f, 1}, {1.4f, .2f}, {2.1f, 1.7f}, {3.6f, 1.9f}, {4.15f, .2f}, {4.8f, 2.3f}, {5.5f, .5f}};
        for (float[] k : knees) stand(b, k[0], Ease.EASE, k[0] > 1.5f && k[0] < 5 ? 1.1f : 0, k[1], 5);
        // The slap: the head snaps back and rings, the torso jolts.
        b.jiggle(ch(HEAD, RX), 4, .17f, 1, -26).jiggle(ch(BODY, RX), 4.6f, .2f, 1, -10).jiggle(ch(HEAD, RZ), 3.5f, .2f, 1, 8);
        clear(b, false, new float[][] {
            {ch(RIGHT_ARM, RZ), .85f, 17.2f, .75f}, {ch(RIGHT_ARM, RX), .88f, -5.8f, .75f},
            {ch(RIGHT_ARM, RZ), .88f, 10.5f, .75f}, {ch(RIGHT_ARM, RY), 1.26f, 4.8f, .25f},
            {ch(RIGHT_ARM, RY), 3.74f, 7.5f, .25f}, {ch(RIGHT_ARM, RZ), 3.74f, 3.5f, .25f}});
        return b.build();
    }

    /**
     * Salute at 100 BPM over 6 beats: at ease with the feet apart, a dip, snap to attention (heels together, up tall) as the hand
     * whips to the brow and rings, a crisp hold with a breathing chest, the arm cuts down, back to ease.
     */
    static Emote salute() {
        Emote.Builder b = new Emote.Builder(SALUTE, "Salute", 100, 6).groundLock().plant();
        // beat, rx, ry, rz of the saluting arm
        float[][] right = {{0, 14, 0, 10}, {.6f, 24, 0, 34}, {1.05f, -154, -31, 0}, {1.35f, -144, -30, 0}, {1.7f, -149, -30, 0},
            {2.7f, -151, -31, 0}, {3.6f, -148, -30, 0}, {4, -156, -31, 0}, {4.35f, 10, 0, 2}, {4.8f, 1, 0, 8}};
        for (float[] a : right) pose(b, RIGHT_ARM, a[0], a[1], a[2], a[3], a[0] == .6f || a[0] == 4 ? Ease.IN : Ease.EASE);
        float[][] left = {{0, 14, -10}, {.6f, 24, -28}, {1.05f, -4, 0}, {1.35f, 1, -3}, {4, 1, -3}, {4.35f, -6, -12}, {4.9f, 12, -9}};
        for (float[] a : left) b.key(ch(LEFT_ARM, RX), a[0], a[1], Ease.EASE).key(ch(LEFT_ARM, RZ), a[0], a[2], Ease.EASE);
        b.track(ch(BODY, RX), Ease.EASE, 0, 5, .6f, 13, 1.1f, -7, 1.5f, -3, 2.2f, -6, 2.9f, -2.5f, 3.6f, -6, 4, -4, 4.4f, 6, 5.2f, 3);
        b.track(ch(HEAD, RX), Ease.EASE, 0, 3, .65f, 12, 1.15f, -11, 1.6f, -6, 2.3f, -9, 3, -6, 3.7f, -9, 4.45f, 7, 5.1f, -1);
        b.track(ch(BODY, RY), Ease.EASE, 0, 0, .6f, -12, 1.1f, 3, 1.6f, 0);
        b.track(ch(HEAD, RY), Ease.EASE, 0, -9, .7f, 0, 4.35f, 0, 5.2f, 10);
        for (int a = RIGHT_ARM; a <= LEFT_ARM; a++)    // the shoulders ride the breath
            b.track(ch(a, Y), Ease.EASE, 0, 0, 1.5f, 0, 2.2f, -.6f, 2.9f, 0, 3.6f, -.6f, 4.2f, 0);
        float[][] legs = {{0, 1.1f, .3f, 11}, {.6f, 0, 1.9f, 11}, {1.05f, 0, 0, 0}, {4.05f, 0, 0, 0}, {4.4f, 0, 1.3f, 8}, {4.9f, -.6f, 0, 11},
            {5.4f, .3f, .4f, 11}};
        for (float[] l : legs) stand(b, l[0], Ease.EASE, l[1], l[2], l[3]);
        b.jiggle(ch(RIGHT_ARM, RX), 5.5f, .16f, 1.08f, 12, 4.36f, 8).jiggle(ch(HEAD, RX), 4.5f, .2f, 1.1f, -6, 4.36f, 6);
        clear(b, false, new float[][] {
            {ch(RIGHT_ARM, RX), 1.02f, 15, .75f}, {ch(RIGHT_ARM, RY), 1.02f, 11.1f, .75f},
            {ch(RIGHT_ARM, RY), 1.68f, 11.2f, .75f}, {ch(RIGHT_ARM, RZ), 1.68f, -9.3f, .75f},
            {ch(RIGHT_ARM, RY), 2.22f, 13.3f, .25f}, {ch(RIGHT_ARM, RZ), 2.22f, -2.7f, .25f},
            {ch(RIGHT_ARM, RY), 2.86f, 6.7f, .75f}, {ch(RIGHT_ARM, RZ), 2.86f, -16.5f, .75f},
            {ch(RIGHT_ARM, RY), 3.5f, 9.5f, .45f}, {ch(RIGHT_ARM, RZ), 3.5f, -7.5f, .45f},
            {ch(RIGHT_ARM, RY), 4.12f, 17.2f, .75f}, {ch(RIGHT_ARM, RZ), 4.12f, -6.9f, .75f},
            {ch(RIGHT_ARM, RX), 4.34f, 1.8f, .25f}, {ch(RIGHT_ARM, RZ), 4.34f, 3.3f, .25f}});
        return b.build();
    }

    /**
     * Shrug at 100 BPM, two of them over 8 beats: a little sink, then shoulders up and hands out wide, weight onto one hip, the head
     * tilted and shaking "no idea", everything dropped loose; then the same to the other side.
     */
    static Emote shrug() {
        Emote.Builder b = new Emote.Builder(SHRUG, "Shrug", 100, 8).groundLock().plant();
        for (int n = 0; n < 2; n++) {
            float at = 4 * n, s = n == 0 ? 1 : -1; // the hip that takes the weight
            // beat, rx, ry, rz (out from the side), shoulder up, torso pitch, knees
            float[][] keys = {{0, -4, 0, 9, 0, 1, .2f}, {.55f, -10, -14, 2, 1, 9, 1.7f}, {1.1f, -34, 48, 12, -2, -7, 0},
                {1.45f, -28, 40, 8, -1.6f, -3, .6f}, {2, -32, 46, 11, -2, -5, .2f}, {2.6f, -28, 42, 8, -1.6f, -3, .7f},
                {2.95f, -34, 48, 12, -2, -5, .1f}, {3.4f, 8, 0, 4, .8f, 7, 1.6f}};
            for (float[] k : keys) {
                float t = at + k[0];
                arms(b, t, Ease.EASE, k[1], k[2], k[3]);
                both(b, ch(RIGHT_ARM, Y), t, k[4], Ease.EASE);
                float apart = Math.max(0, -k[4] * .6f); // the raised shoulders move out, clear of the head
                b.key(ch(RIGHT_ARM, X), t, -apart, Ease.EASE).key(ch(LEFT_ARM, X), t, apart, Ease.EASE);
                b.key(ch(HEAD, Y), t, Math.max(0, -k[4] * .35f), Ease.EASE); // the head sinks between the shoulders
                b.key(ch(BODY, RX), t, k[5], Ease.EASE);
                float weight = k[0] > 1 && k[0] < 3.2f ? 1 : 0;
                stand(b, t, Ease.EASE, 2.2f * weight * s, k[6], 7);
                b.key(ch(BODY, RZ), t, -6 * weight * s, Ease.EASE);
            }
            b.track(ch(HEAD, RZ), Ease.EASE, at, 0, at + .6f, -5 * s, at + 1.2f, 23 * s, at + 2.9f, 17 * s, at + 3.55f, -3 * s);
            b.track(ch(HEAD, RY), Ease.EASE, at + .7f, 0, at + 1.35f, -14 * s, at + 1.8f, 19 * s, at + 2.25f, -19 * s,
                at + 2.7f, 16 * s, at + 3.3f, 0);
            b.track(ch(HEAD, RX), Ease.EASE, at, 0, at + .55f, 9, at + 1.15f, -10, at + 2.9f, -5, at + 3.45f, 9);
        }
        for (int a = RIGHT_ARM; a <= LEFT_ARM; a++)
            b.jiggle(ch(a, RZ), 3.6f, .18f, 3.3f, a == RIGHT_ARM ? -8 : 8, 7.3f, a == RIGHT_ARM ? -8 : 8);
        b.jiggle(ch(HEAD, RX), 4, .2f, 3.35f, 9, 7.35f, 9);
        for (int n = 0; n < 2; n++) { // the shoulders stay clear of the tilted, shaking head
            b.nudge(ch(RIGHT_ARM, X), 4 * n + 1.8f, -.7f, .5f).nudge(ch(LEFT_ARM, X), 4 * n + 1.8f, .7f, .5f);
        }
        for (int n = 0; n < 2; n++)
            b.nudge(ch(RIGHT_ARM, X), 4 * n + 2.69f, -.55f, .4f).nudge(ch(LEFT_ARM, X), 4 * n + 2.69f, .55f, .4f);
        return b.build();
    }

    /**
     * Dab at 115 BPM over 8 beats, one to each side: bounce on the beat, wind up the other way, snap (face into one arm, the other
     * straight out and up along the same line, the body leaning with it), hold a beat while it rings, let go.
     */
    static Emote dab() {
        Emote.Builder b = new Emote.Builder(DAB, "Dab", 115, 8).groundLock().plant();
        for (int n = 0; n < 2; n++) {
            float at = 4 * n, s = n == 0 ? 1 : -1; // where the dab points: 1 the player's left (+x)
            int far = n == 0 ? LEFT_ARM : RIGHT_ARM, face = n == 0 ? RIGHT_ARM : LEFT_ARM;
            // The straight arm and the one across the face: rx, ry, rz as for a dab to the left (yaw and roll mirror with s).
            float[][] straight = {{0, -10, 0, -12}, {.5f, -32, 0, -2}, {1.15f, -40, 0, 38}, {1.6f, 0, 0, -138},
                {1.9f, 0, 0, -127}, {2.3f, 0, 0, -134}, {2.85f, 0, 0, -132}, {3.5f, -20, 0, -20}};
            // The bent arm: also pivot x (mirrors with s), y, z, so the face sinks into its crook instead of into the arm.
            float[][] across = {{0, -10, 0, 12, 0, 0, 0}, {.5f, -36, -4, 8, 0, 0, 0}, {1.15f, -34, 8, 58, 0, 0, 0},
                {1.6f, 3, -11, -118, 2.1f, 2.4f, -4}, {1.9f, 0, -24, -125, 2.1f, 2.4f, -4}, {2.3f, -3, -10, -118, 2.1f, 2.4f, -4},
                {2.85f, -2, -21, -122, 2.1f, 2.4f, -4}, {3.5f, -36, -12, 8, 0, 0, 0}};
            for (int i = 0; i < straight.length; i++) {
                float[] f = straight[i], g = across[i];
                Ease ease = i == 2 ? Ease.IN : Ease.EASE;
                pose(b, far, at + f[0], f[1], s * f[2], s * f[3], ease);
                pose(b, face, at + g[0], g[1], s * g[2], s * g[3], ease);
                b.key(ch(face, X), at + g[0], s * g[4], Ease.EASE).key(ch(face, Y), at + g[0], g[5], Ease.EASE);
                b.key(ch(face, Z), at + g[0], g[6], Ease.EASE);
            }
            // beat, torso lean, twist, pitch, head pitch, yaw, tilt, hips, knees (all towards s)
            float[][] body = {{0, 0, 0, 2, 0, 0, 0, 0, .2f}, {.5f, -2, 5, 8, 8, 0, 0, -.5f, 1.8f}, {1.15f, -12, 18, 4, -6, 16, -10, 1.6f, .8f},
                {1.65f, 17, -16, 9, 30, -30, 20, -2.8f, 1.6f}, {2, 13, -12, 7, 23, -26, 17, -2.2f, .6f}, {2.5f, 15, -14, 9, 29, -29, 19, -2.5f, 1.4f},
                {3, 14, -13, 8, 26, -28, 18, -2.4f, .7f}, {3.5f, 1, 0, 8, 6, -2, 1, 0, 1.8f}};
            for (float[] k : body) {
                float t = at + k[0];
                Ease ease = k[0] == 1.15f ? Ease.IN : Ease.EASE;
                pose(b, BODY, t, k[3], s * k[2], s * k[1], ease);
                pose(b, HEAD, t, k[4], s * k[5], s * (k[6] - k[1]), ease);
                stand(b, t, ease, s * k[7], k[8], 10);
            }
        }
        b.jiggle(ch(LEFT_ARM, RZ), 5, .17f, 1.62f, -12, 5.62f, -7).jiggle(ch(RIGHT_ARM, RZ), 5, .17f, 1.62f, 7, 5.62f, 12);
        b.jiggle(ch(BODY, RZ), 4.5f, .2f, 1.62f, 5, 5.62f, -5).jiggle(ch(HEAD, RX), 4.5f, .2f, 1.62f, 9, 5.62f, 9);
        clear(b, true, new float[][] {
            {ch(RIGHT_ARM, RX), 3.24f, -27.3f, .45f}, {ch(RIGHT_ARM, RY), 3.24f, 2.4f, .45f},
            {ch(LEFT_ARM, RX), 1.04f, -10.1f, .75f}, {ch(LEFT_ARM, RY), 1.04f, -13.1f, .75f},
            {ch(LEFT_ARM, RZ), 1.04f, -20.1f, .75f}, {ch(LEFT_ARM, X), 1.04f, .1f, .75f},
            {ch(LEFT_ARM, RX), 1.56f, -19, .25f}, {ch(LEFT_ARM, RY), 1.56f, -22.1f, .25f},
            {ch(LEFT_ARM, X), 1.56f, .3f, .25f}, {ch(LEFT_ARM, RX), 2, 1.7f, .75f}, {ch(LEFT_ARM, RY), 2, -26.8f, .75f},
            {ch(LEFT_ARM, RZ), 2, -9.1f, .75f}, {ch(LEFT_ARM, X), 2, .6f, .75f}, {ch(LEFT_ARM, Y), 2, .2f, .75f},
            {ch(LEFT_ARM, Z), 2, .2f, .75f}, {ch(LEFT_ARM, RY), 2.62f, -15.2f, .45f}, {ch(LEFT_ARM, Z), 2.62f, .5f, .45f},
            {ch(LEFT_ARM, RX), 3.11f, -21.2f, .75f}, {ch(LEFT_ARM, RY), 3.11f, -17.5f, .75f},
            {ch(LEFT_ARM, RZ), 3.11f, 9.6f, .75f}, {ch(LEFT_ARM, Z), 3.11f, 1.1f, .75f}});
        return b.build();
    }

    /**
     * Taunt at 125 BPM over 8 beats: "nyah nyah" (hands up by the ears flapping, hips wiggling, head lolling), then "come at me"
     * (arms flung wide with the chest out, two big beckons leaning back).
     */
    static Emote taunt() {
        Emote.Builder b = new Emote.Builder(TAUNT, "Taunt", 125, 8).groundLock().plant();
        // Nyah nyah: a flap and a hip wiggle every half beat.
        for (int i = 0; i < 7; i++) {
            float t = .5f + .5f * i, s = i % 2 == 0 ? 1 : -1;
            arms(b, t, Ease.EASE, -14, 0, i % 2 == 0 ? 150 : 112);
            b.key(ch(BODY, RZ), t, 9 * s, Ease.EASE).key(ch(BODY, RY), t, -8 * s, Ease.EASE);
            b.key(ch(BODY, RX), t, 11, Ease.EASE);
            b.key(ch(HEAD, RZ), t, (i / 2 % 2 == 0 ? 17 : -17) - 9 * s, Ease.EASE);
            b.key(ch(HEAD, RX), t, -10, Ease.EASE);
            stand(b, t, Ease.EASE, -2.4f * s, 1.2f, 12);
            stand(b, t + .25f, Ease.EASE, 0, 2.2f, 12);
        }
        // Come at me. beat, rx, ry (out), rz (out), torso pitch, head pitch, head tilt, hips, knees
        float[][] keys = {{4.1f, -20, 0, 40, 14, 6, 0, 0, 2.4f}, {4.6f, -18, 0, 108, -13, -15, 8, 0, 0},
            {5, -16, 0, 94, -9, -11, 10, .8f, .8f}, {5.4f, -82, 34, 8, 3, 2, 12, .8f, 1.8f}, {5.75f, -126, 30, 16, -15, -20, 6, 0, 0},
            {6.15f, -80, 34, 8, 4, 3, -8, -.8f, 1.8f}, {6.5f, -128, 30, 16, -16, -22, -12, -.8f, 0}, {6.9f, -82, 34, 8, 2, 0, -10, 0, 1.6f},
            {7.35f, -30, 0, 104, -11, -16, 0, 0, .2f}, {0, -20, 0, 40, 6, 0, 0, 0, 1.6f}};
        for (float[] k : keys) {
            arms(b, k[0], Ease.EASE, k[1], k[2], k[3]);
            b.key(ch(BODY, RX), k[0], k[4], Ease.EASE).key(ch(BODY, RZ), k[0], 0, Ease.EASE).key(ch(BODY, RY), k[0], 0, Ease.EASE);
            b.key(ch(HEAD, RX), k[0], k[5], Ease.EASE).key(ch(HEAD, RZ), k[0], k[6], Ease.EASE);
            stand(b, k[0], Ease.EASE, k[7], k[8], 12);
        }
        b.jiggle(ch(HEAD, RX), 4.2f, .18f, 4.6f, -9, 5.75f, -8, 6.5f, -8);
        for (int a = RIGHT_ARM; a <= LEFT_ARM; a++)
            b.jiggle(ch(a, RZ), 4.4f, .18f, 4.62f, a == RIGHT_ARM ? 12 : -12, 7.37f, a == RIGHT_ARM ? 8 : -8);
        clear(b, false, new float[][] {
            {ch(RIGHT_ARM, RX), 1.5f, -2.2f, .75f}, {ch(RIGHT_ARM, RY), 1.5f, 15.4f, .75f},
            {ch(RIGHT_ARM, RZ), 1.5f, -4.5f, .75f}, {ch(RIGHT_ARM, X), 1.5f, -1.1f, .75f},
            {ch(RIGHT_ARM, Y), 1.5f, .3f, .75f}, {ch(RIGHT_ARM, Z), 1.5f, -.2f, .75f},
            {ch(RIGHT_ARM, RX), 1.98f, -2.2f, .25f}, {ch(RIGHT_ARM, RY), 1.98f, -12.8f, .25f},
            {ch(RIGHT_ARM, RZ), 1.98f, 1.9f, .25f}, {ch(RIGHT_ARM, X), 1.98f, -.3f, .25f},
            {ch(RIGHT_ARM, Y), 1.98f, .4f, .25f}, {ch(RIGHT_ARM, RX), 3.5f, -4.7f, .75f},
            {ch(RIGHT_ARM, RY), 3.5f, 15, .75f}, {ch(RIGHT_ARM, RZ), 3.5f, -4.5f, .75f},
            {ch(RIGHT_ARM, X), 3.5f, -1.1f, .75f}, {ch(RIGHT_ARM, Y), 3.5f, .4f, .75f},
            {ch(RIGHT_ARM, RZ), 3.73f, -15.5f, .25f}, {ch(RIGHT_ARM, RZ), 3.78f, -13.9f, .25f},
            {ch(RIGHT_ARM, RX), 7.2f, -3.9f, .25f}, {ch(RIGHT_ARM, RY), 7.2f, -5.2f, .25f},
            {ch(RIGHT_ARM, RZ), 7.2f, -30, .25f}, {ch(RIGHT_ARM, RX), 7.6f, 7.2f, .75f},
            {ch(RIGHT_ARM, RY), 7.6f, 1.2f, .75f}, {ch(RIGHT_ARM, RZ), 7.6f, -13.5f, .75f},
            {ch(RIGHT_ARM, X), 7.6f, -.1f, .75f}, {ch(LEFT_ARM, RX), .25f, 6.2f, .75f}, {ch(LEFT_ARM, RZ), .25f, 18, .75f},
            {ch(LEFT_ARM, RX), .3f, 3.4f, .25f}, {ch(LEFT_ARM, RZ), .3f, 11.4f, .25f}, {ch(LEFT_ARM, RX), .75f, 2.3f, .75f},
            {ch(LEFT_ARM, X), .75f, .7f, .75f}, {ch(LEFT_ARM, RZ), 1, 33.5f, .75f}, {ch(LEFT_ARM, X), 1, 1.1f, .75f},
            {ch(LEFT_ARM, RY), 2.58f, 6.5f, .25f}, {ch(LEFT_ARM, RZ), 2.58f, 3.8f, .25f},
            {ch(LEFT_ARM, X), 2.58f, 1.1f, .25f}, {ch(LEFT_ARM, RX), 3, -6, .45f}, {ch(LEFT_ARM, RY), 3, -13.7f, .45f},
            {ch(LEFT_ARM, RZ), 3, -24.5f, .45f}, {ch(LEFT_ARM, X), 3, 1.1f, .45f}, {ch(LEFT_ARM, Y), 3, .4f, .45f},
            {ch(LEFT_ARM, Z), 3, -.3f, .45f}, {ch(LEFT_ARM, RX), 4.75f, 4.1f, .75f}, {ch(LEFT_ARM, RY), 4.75f, 4.4f, .75f},
            {ch(LEFT_ARM, RZ), 4.75f, 33.4f, .75f}, {ch(LEFT_ARM, RX), 5.1f, 16.5f, .75f},
            {ch(LEFT_ARM, RY), 5.1f, -2.8f, .75f}, {ch(LEFT_ARM, RZ), 5.1f, 20.7f, .75f}});
        b.nudge(ch(LEFT_ARM, X), .36f, .4f, .35f);
        return b.build();
    }

    /**
     * Small corrections that carry an arm round the head, torso or legs on its way through: channel, beat, amount, half
     * width in beats. {@code mirrored} repeats each on the other side four beats later.
     */
    private static void clear(Emote.Builder b, boolean mirrored, float[][] nudges) {
        for (float[] n : nudges) {
            int c = (int) n[0];
            b.nudge(c, n[1], n[2], n[3]);
            if (mirrored) {
                int axis = c % 6, other = c / 6 == RIGHT_ARM ? c + 6 : c - 6;
                b.nudge(other, n[1] + 4, axis == RY || axis == RZ || axis == X ? -n[2] : n[2], n[3]);
            }
        }
    }

    /** Rotation keys (degrees) of one part. */
    private static void pose(Emote.Builder b, int part, float beat, float rx, float ry, float rz, Ease ease) {
        b.key(ch(part, RX), beat, rx, ease).key(ch(part, RY), beat, ry, ease).key(ch(part, RZ), beat, rz, ease);
    }

    /** Both arms mirrored: {@code out} yaws the right arm towards the player's right, {@code roll} lifts it out from the side. */
    private static void arms(Emote.Builder b, float beat, Ease ease, float rx, float out, float roll) {
        pose(b, RIGHT_ARM, beat, rx, out, roll, ease);
        pose(b, LEFT_ARM, beat, rx, -out, -roll, ease);
    }

    /** The same key on a right part's channel and on its left twin's. */
    private static void both(Emote.Builder b, int rightChannel, float beat, float value, Ease ease) {
        b.key(rightChannel, beat, value, ease).key(rightChannel + 6, beat, value, ease);
    }

    /**
     * A key of the stance, for a planted, ground-locked emote: the hips {@code shift} pixels to the player's left, the knees giving
     * {@code dip} pixels (the legs ride up into the torso and the ground lock lowers the body), each leg {@code splay} degrees out.
     */
    private static void stand(Emote.Builder b, float beat, Ease ease, float shift, float dip, float splay) {
        float lean = (float) Math.toDegrees(Math.asin(shift / 12));
        b.key(ch(RIGHT_LEG, RZ), beat, lean + splay, ease).key(ch(LEFT_LEG, RZ), beat, lean - splay, ease);
        both(b, ch(RIGHT_LEG, Y), beat, -dip, ease);
        both(b, ch(RIGHT_LEG, Z), beat, -.1f, ease); // a hair in front of the torso: no flicker where they overlap
    }

    /**
     * Twerking: 8 beats at 140 BPM, bent over in a wide squat with the hands on the knees. Three pops (down and tail up on the beat),
     * three fast hip wags, a hop, then a slam that holds for two beats while the head turns to look back at it.
     * The jiggle is springs (Emote.Builder.jiggle), kicked by every pop, wag and the slam: each "cheek" (a leg swinging about its
     * planted sole, so its top moves and its foot does not) is thrown down and back, overshoots and rings down, the two a little
     * apart so they wobble against each other; the hips shimmy sideways and the torso rocks the same way. In the hold it is all that
     * moves, until it settles.
     */
    static Emote twerk() {
        Emote.Builder b = new Emote.Builder(TWERK, "Twerking", 140, 8).groundLock().plant();
        for (int k = 0; k < 3; k++) {
            squat(b, k, 64, -44, 0, Ease.EASE);       // the pop: arrives at full speed and stops dead (IN before it), so the springs fire
            squat(b, k + .5f, 46, -34, 0, Ease.IN);
        }
        squat(b, 3, 58, -42, 11, Ease.IN);            // the wags stay low
        squat(b, 3.5f, 56, -40, -11, Ease.IN);
        squat(b, 4, 58, -42, 11, Ease.EASE);
        squat(b, 4.5f, 36, -24, 0, Ease.IN);          // the hop
        squat(b, 5, 68, -52, 0, Ease.LINEAR);         // the slam, held
        squat(b, 7.25f, 68, -52, 0, Ease.EASE);
        squat(b, 7.5f, 46, -34, 0, Ease.IN);
        b.track(ch(RIGHT_ARM, RZ), 0, -6).track(ch(LEFT_ARM, RZ), 0, 6);
        // The look back over the shoulder, through the hold.
        b.track(ch(HEAD, RY), Ease.EASE, 4.5f, 0, 5.3f, 70, 7.2f, 70, 7.6f, 0);

        // The springs. Per hit: how far both cheeks are thrown (pixels), how much more the right one than the left, the sideways
        // shimmy and the torso's rock (degrees), and the angle between torso and legs there (the squat keys above).
        float[] hits = {0, 1, 2, 3, 3.5f, 4, 5};
        float[] both = {1.6f, 1.6f, 1.6f, .5f, .5f, .5f, 3.6f}, apart = {1.6f, -1.6f, 1.6f, 1.5f, -1.5f, 1.5f, 1.4f};
        float[] shimmy = {6, -6, 6, 9, -9, 9, 12}, rock = {5, 5, 5, 2, 2, 2, 9}, bend = {108, 108, 108, 100, 96, 100, 120};
        for (int side = 0; side < 2; side++) {
            int leg = RIGHT_LEG + side, n = hits.length;
            // A cheek: the leg turns about its planted sole, 1 radian per 12 px that its top travels across the leg. The top is the
            // pivot, which hangs off the torso: its offsets are in the torso's frame, "down" being along the torso.
            float[] px = new float[n], down = new float[n], back = new float[n];
            for (int i = 0; i < n; i++) {
                px[i] = both[i] + (side == 0 ? apart[i] : -apart[i]);
                down[i] = px[i] * (float) Math.sin(Math.toRadians(bend[i]));
                back[i] = px[i] * (float) Math.cos(Math.toRadians(bend[i]));
            }
            b.jiggle(ch(leg, RX), 5, .1f, kicks(hits, px, (float) -Math.toDegrees(1 / 12.0)));
            b.jiggle(ch(leg, Y), 5, .1f, kicks(hits, down, 1)).jiggle(ch(leg, Z), 5, .1f, kicks(hits, back, 1));
            // Sideways about the soles as well: 8.9 px of hip per radian.
            b.jiggle(ch(leg, RZ), 4.2f, .12f, kicks(hits, shimmy, 1)).jiggle(ch(leg, X), 4.2f, .12f, kicks(hits, shimmy, (float) Math.toRadians(8.9)));
        }
        b.jiggle(ch(BODY, RX), 4.6f, .13f, kicks(hits, rock, 1));
        b.jiggle(ch(HEAD, RX), 4.6f, .13f, kicks(hits, rock, -1)); // the head stays level
        return b.build();
    }

    /**
     * One key of the twerk's squat (degrees): the torso tipped forward, the legs leaning back from the feet, the head level, hands on
     * the knees. {@code wag} leans both legs one way (planted feet: the hips go the other) and rolls the torso against it.
     */
    private static void squat(Emote.Builder b, float beat, float torso, float legs, float wag, Ease ease) {
        double t = Math.toRadians(torso), l = Math.toRadians(legs);
        // From the shoulder (2 px down the torso) to the knee (6 px down the leg from the hip), as an arm angle against the torso.
        float arms = (float) Math.toDegrees(Math.atan2(10 * Math.sin(t) + 6 * Math.sin(l), 10 * Math.cos(t) + 6 * Math.cos(l))) - torso;
        // A wide stance: each sole 2.2 px out from its hip, however deep the squat.
        float splay = (float) Math.toDegrees(Math.asin(2.2 / (12 * Math.cos(l))));
        b.key(ch(BODY, RX), beat, torso, ease).key(ch(HEAD, RX), beat, -torso, ease);
        b.key(ch(BODY, RZ), beat, -.65f * wag, ease).key(ch(HEAD, RZ), beat, .65f * wag, ease);
        for (int side = 0; side < 2; side++) {
            b.key(ch(RIGHT_LEG + side, RX), beat, legs, ease).key(ch(RIGHT_ARM + side, RX), beat, arms, ease);
            b.key(ch(RIGHT_LEG + side, RZ), beat, (side == 0 ? splay : -splay) + wag, ease);
        }
    }

    /** For Builder.jiggle: beat, kick, beat, kick... with kick = values[i] * scale. */
    private static float[] kicks(float[] beats, float[] values, float scale) {
        float[] out = new float[beats.length * 2];
        for (int i = 0; i < beats.length; i++) {
            out[2 * i] = beats[i];
            out[2 * i + 1] = values[i] * scale;
        }
        return out;
    }

    /** An arm up at {@code upBeat} and {@code upBeat} + 2, down between; {@code side} -1 right, 1 left (mirrors yaw and roll). */
    private static void pump(Emote.Builder b, int arm, float upBeat, int side) {
        for (int k = 0; k < 2; k++) {
            float up = upBeat + 2 * k, down = up + 1;
            b.key(ch(arm, RX), up, -110, Ease.EASE).key(ch(arm, RX), down, -42, Ease.OUT);
            b.key(ch(arm, RY), up, 16 * side, Ease.EASE).key(ch(arm, RY), down, 8 * side, Ease.OUT);
            b.key(ch(arm, RZ), up, 2 * side, Ease.EASE).key(ch(arm, RZ), down, -8 * side, Ease.OUT);
        }
    }
}
