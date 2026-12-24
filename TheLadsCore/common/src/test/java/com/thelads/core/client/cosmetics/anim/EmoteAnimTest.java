package com.thelads.core.client.cosmetics.anim;

import com.thelads.core.client.cosmetics.Emotes;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static com.thelads.core.client.cosmetics.anim.Emote.*;
import static org.junit.jupiter.api.Assertions.*;

class EmoteAnimTest {
    private static final Emote GROOVE = EmoteLibrary.get(EmoteLibrary.GROOVE);
    private final UUID self = UUID.randomUUID(), other = UUID.randomUUID();
    private final List<String> sent = new ArrayList<>();

    @AfterEach
    void clear() {
        Emotes.remove(self);
        Emotes.remove(other);
        Emotes.setOutbound(null);
        EmoteAnimator.reset();
    }

    @Test
    void loopIsSeamless() {
        for (String id : EmoteLibrary.ids()) {
            Emote emote = EmoteLibrary.get(id);
            float[] a = new float[CHANNELS], b = new float[CHANNELS];
            emote.sample(0, a);
            emote.sample(emote.periodMs, b);
            assertArrayEquals(a, b, 1e-4f, emote.id + ": t = 0 and t = period are the same pose");
            // No jumps anywhere in the loop, the wrap included: at most 0.2 rad (or px) per millisecond on any channel
            // (snaps, claps and springs are fast, but they never jump).
            float step = 0.1f;
            emote.sample(-0.5, a);
            for (double t = 0; t <= emote.periodMs + 1; t += 0.5) {
                emote.sample(t, b);
                for (int c = 0; c < CHANNELS; c++) assertTrue(Math.abs(a[c] - b[c]) < step, emote.id + " channel " + c + " jumps at " + t + " ms");
                System.arraycopy(b, 0, a, 0, CHANNELS);
            }
        }
        assertTrue(GROOVE.rightArm && GROOVE.leftArm, "the groove pumps both arms: first person shows both");
        assertEquals(4 * 60_000f / 115, GROOVE.periodMs, 0.01f, "4 beats at 115 BPM");
        Emote floss = EmoteLibrary.get(EmoteLibrary.FLOSS);
        assertTrue(floss != null && floss.rightArm && floss.leftArm, "floss swings both arms");
    }

    @Test
    void newEmotesKeepTheirSpeedOverTheWrap() {
        float[] before = new float[CHANNELS], at = new float[CHANNELS], after = new float[CHANNELS];
        for (String id : EmoteLibrary.ids()) {
            if (id.equals(EmoteLibrary.GROOVE) || id.equals(EmoteLibrary.TWERK)) continue; // twerk is kicked on beat 0
            Emote emote = EmoteLibrary.get(id);
            emote.sample(emote.periodMs - 1, before);
            emote.sample(0, at);
            emote.sample(1, after);
            for (int c = 0; c < CHANNELS; c++)
                assertEquals(at[c] - before[c], after[c] - at[c], 0.005f, id + " channel " + c + " changes speed at the wrap");
        }
    }

    @Test
    void feetNeverGoThroughTheFloorAndCheerJumps() {
        float[] v = new float[CHANNELS];
        for (String id : EmoteLibrary.ids()) {
            if (id.equals(EmoteLibrary.GROOVE)) continue; // not ground-locked
            Emote emote = EmoteLibrary.get(id);
            double highest = 24;
            for (double t = 0; t < emote.periodMs; t += 2) {
                emote.sample(t, v);
                double foot = lowestFoot(v);
                assertTrue(foot < 24.01, id + " puts a foot through the floor at " + t + " ms: " + foot);
                highest = Math.min(highest, foot);
            }
            if (id.equals(EmoteLibrary.CHEER)) assertTrue(highest < 18, "cheer jumps: " + highest);
            else assertEquals(24, highest, 0.01, id + " stays on the floor");
        }
    }

    /** The lowest corner of either sole (model pixels, y down; the floor is 24). */
    private static double lowestFoot(float[] v) {
        double lowest = -100;
        for (int leg = RIGHT_LEG; leg <= LEFT_LEG; leg++) {
            double rx = v[ch(leg, RX)], ry = v[ch(leg, RY)], rz = v[ch(leg, RZ)];
            for (int corner = 0; corner < 4; corner++) {
                double x = (corner & 1) == 0 ? -2 : 2, y = 12, z = (corner & 2) == 0 ? -2 : 2;
                double y1 = y * Math.cos(rx) - z * Math.sin(rx), z1 = y * Math.sin(rx) + z * Math.cos(rx);
                double x2 = x * Math.cos(ry) + z1 * Math.sin(ry);
                double y3 = x2 * Math.sin(rz) + y1 * Math.cos(rz);
                lowest = Math.max(lowest, y3 + rest(leg, 1) + v[ch(leg, Y)] + v[ROOT + 1]);
            }
        }
        return lowest;
    }

    /** Groove and Twerking are approved as they are: their poses at 0, 13, 37, 61 and 89 % of the loop. */
    @Test
    void grooveAndTwerkAreUnchanged() {
        assertPoses(EmoteLibrary.GROOVE, GROOVE_POSES);
        assertPoses(EmoteLibrary.TWERK, TWERK_POSES);
    }

    private static void assertPoses(String id, float[][] poses) {
        double[] at = {0, .13, .37, .61, .89};
        Emote emote = EmoteLibrary.get(id);
        float[] v = new float[CHANNELS];
        for (int i = 0; i < at.length; i++) {
            emote.sample(at[i] * emote.periodMs, v);
            assertArrayEquals(poses[i], v, 1e-5f, id + " at " + at[i] + " of the loop");
        }
    }

    private static final float[][] GROOVE_POSES = {
        {0.2617994f, 0.05235988f, 0.01745329f, 0.0f, 0.0f, 0.0f, 0.10471976f, 0.13962634f, 0.08726646f, 0.0f, 0.0f, 0.0f, -1.8151424f, -0.13962634f, 0.052359875f, -0.07687092f, -0.44752693f, 0.90288794f, -0.62831855f, 0.27925268f, -0.05235988f, -0.21187305f, 0.41554856f, -0.4888431f, -0.19198622f, 0.0f, 0.10471976f, -0.84058297f, -0.25991917f, 1.5065633f, -0.19198622f, 0.0f, -0.017453292f, -0.8918836f, 0.06804943f, 0.9777056f, -1.1f, 0.6377548f, 0.0f},
        {-0.042206254f, 0.0540879f, 0.021809638f, 0.0f, 0.0f, 0.0f, 0.026546877f, 0.14045405f, 0.09770717f, 0.0f, 0.0f, 0.0f, -1.2643176f, -0.06479891f, 0.15530023f, -0.114788055f, -0.4924711f, 0.7525283f, -1.7620621f, 0.40426517f, 0.1133118f, -0.2604885f, 0.47344017f, -0.6473988f, -0.035640463f, 0.0f, 0.0631167f, -1.0981475f, -0.24061584f, 0.5813746f, -0.035640463f, 0.0f, 0.018741207f, -1.1535134f, 0.12643051f, 0.049402297f, -1.5045184f, -0.5198327f, 0.0f},
        {-0.042206265f, -0.008723861f, 8.723838E-4f, 0.0f, 0.0f, 0.0f, 0.026546873f, -0.027043961f, -0.00697909f, 0.0f, 0.0f, 0.0f, -1.7264384f, -0.28666407f, -0.017344948f, 0.014467716f, 0.034138918f, -0.082135215f, -1.335489f, 0.18658209f, -0.05410578f, 0.010567665f, -0.035625815f, 0.18827142f, -0.03564045f, 0.0f, 0.035866097f, 0.07584703f, 0.008794785f, 0.26703134f, -0.03564045f, 0.0f, -0.2928244f, 0.0743649f, -0.017715454f, 0.36978588f, -0.18494065f, -0.4307939f, 0.0f},
        {-0.031494074f, -0.055689692f, -0.021753773f, 0.0f, 0.0f, 0.0f, 0.029301437f, -0.14531529f, -0.09919725f, 0.0f, 0.0f, 0.0f, -1.4034504f, -0.36726087f, -0.062469956f, 0.26656055f, 0.48010826f, -0.6660451f, -1.6821355f, 0.10941678f, -0.09494145f, 0.11252165f, -0.49980044f, 0.78199893f, -0.04114958f, 0.0f, -0.013927997f, 1.166515f, 0.12710571f, 0.072733134f, -0.04114958f, 0.0f, -0.0654829f, 1.1079799f, -0.24525928f, 0.6229899f, 1.4807233f, -0.4782134f, 0.0f},
        {-0.03149405f, 0.017403033f, 0.002610458f, 0.0f, 0.0f, 0.0f, 0.029301442f, 0.04959864f, 0.022623945f, 0.0f, 0.0f, 0.0f, -1.7894623f, -0.21776012f, 0.002584774f, -0.03489399f, -0.114275336f, 0.30641398f, -1.1908473f, 0.24653208f, -0.045368504f, -0.04974699f, 0.11166668f, -0.18936911f, -0.04114959f, 0.0f, 0.29659536f, -0.25109994f, -0.0507555f, 0.44533345f, -0.04114959f, 0.0f, -0.0334716f, -0.25674415f, 0.035102844f, 0.25693586f, -0.054841816f, -0.41969588f, 0.0f}
    };

    private static final float[][] TWERK_POSES = {
        {0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 1.1159737f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.50490093f, 0.0f, -0.10471976f, 0.0f, -1.121394f, 1.796678f, 0.50490093f, 0.0f, 0.10471976f, 0.0f, -1.121394f, 1.796678f, -0.7721205f, 0.0f, 0.2608083f, 0.027607327f, -6.686181f, 10.807361f, -0.7698264f, 0.0f, -0.2546044f, 0.027607327f, -6.709275f, 10.792355f, -0.004235983f, 8.515879f, -2.437858f},
        {0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 1.1530974f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.5442006f, 0.0f, -0.10471976f, 0.0f, -1.1886834f, 1.8280497f, 0.5442006f, 0.0f, 0.10471976f, 0.0f, -1.1886834f, 1.8280497f, -0.82778f, 0.0f, 0.19505043f, -0.55202055f, -6.6286316f, 11.532824f, -0.893293f, 0.0f, -0.3191f, -0.55202055f, -6.1023326f, 12.116583f, 0.15883183f, 8.831854f, -2.7312741f},
        {0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.9489375f, 0.0f, -0.09717316f, 0.0f, 0.0f, 0.0f, 0.3861416f, 0.0f, -0.20189291f, 0.13662577f, -0.3553009f, 1.625594f, 0.3861416f, 0.0f, 0.007546596f, 0.089449406f, -1.3255038f, 1.625594f, -0.7278271f, 0.0f, 0.36705312f, 0.48184776f, -4.588812f, 9.936645f, -0.7192648f, 0.0f, -0.119856015f, 0.45590222f, -5.039749f, 9.87557f, 0.5990451f, 6.2665443f, -1.9616237f},
        {0.0f, 0.5650886f, 0.0f, 0.0f, 0.0f, 0.0f, 0.85938376f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.36574116f, 0.0f, -0.10471976f, 0.0f, -0.69419134f, 1.5148808f, 0.36574116f, 0.0f, 0.10471976f, 0.0f, -0.69419134f, 1.5148808f, -0.6074226f, 0.0f, 0.23124896f, -0.13209215f, -4.404861f, 8.88889f, -0.64313155f, 0.0f, -0.2609326f, -0.13209215f, -4.0682807f, 9.155394f, 0.02261138f, 5.1159f, -1.999398f},
        {0.0f, 1.2217305f, 0.0f, 0.0f, 0.0f, 0.0f, 1.1910838f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.5525241f, 0.0f, -0.10471976f, 0.0f, -1.258693f, 1.8575424f, 0.5525241f, 0.0f, 0.10471976f, 0.0f, -1.258693f, 1.8575424f, -0.90238047f, 0.0f, 0.2901889f, -0.10840385f, -7.594948f, 11.10105f, -0.9063522f, 0.0f, -0.31454933f, -0.10840385f, -7.563052f, 11.135965f, 0.027727365f, 10.3927145f, -1.6861229f}
    };

    @Test
    void blendsInFromVanillaAndOutIntoIt() {
        Emotes.onRemote(other, EmoteLibrary.GROOVE, 0);
        long start = Emotes.get(other).startMs();
        assertEquals(0, EmoteAnimator.pose(other, false, 0, 0, 0, start).weight, 1e-4);
        float half = EmoteAnimator.pose(other, false, 0, 0, 0, start + 100).weight;
        assertTrue(half > 0.4f && half < 0.6f, "halfway through the 200 ms blend-in: " + half);
        assertEquals(1, EmoteAnimator.pose(other, false, 0, 0, 0, start + 200).weight, 1e-4);
        assertEquals(1, EmoteAnimator.pose(other, false, 0, 0, 0, start + 5000).weight, 1e-4);

        Emotes.stop(other);
        float w = 1;
        for (int ms = 50; ms < 280; ms += 50) {
            float next = EmoteAnimator.pose(other, false, 0, 0, 0, start + 5000 + ms).weight;
            assertTrue(next < w && next > 0, "blend-out falls step by step, no cut: " + next + " at " + ms + " ms");
            w = next;
        }
        EmotePose last = EmoteAnimator.pose(other, false, 0, 0, 0, start + 5000 + 300);
        assertEquals(0, last.weight, "a finished blend-out reports weight 0 once (the model goes back to vanilla)");
        assertNull(Emotes.get(other), "and leaves Emotes");
        assertNull(EmoteAnimator.pose(other, false, 0, 0, 0, start + 5400));
    }

    @Test
    void poseBlendsPartsWithVanilla() {
        EmotePose pose = new EmotePose();
        pose.v[ch(RIGHT_ARM, RX)] = -2;
        pose.v[ch(HEAD, RX)] = 0.2f;
        pose.v[ch(RIGHT_LEG, Y)] = 1;
        pose.weight = 0.5f;
        assertEquals(-0.75f, pose.rot(RIGHT_ARM, RX, 0.5f), 1e-6, "arms lerp from vanilla's walk swing to the emote");
        assertEquals(0.4f, pose.rot(HEAD, RX, 0.3f), 1e-6, "the head nods on top of where the player looks");
        assertEquals(12.5f, pose.pos(RIGHT_LEG, 1, 12), 1e-6);
    }

    @Test
    void remotePlayerWhoMovesStopsHereFirst() {
        Emotes.onRemote(other, EmoteLibrary.GROOVE, 1000);
        long t = System.currentTimeMillis();
        EmoteAnimator.pose(other, true, 10, 64, 10, t);
        EmoteAnimator.pose(other, true, 10.1, 64, 10, t + 50);
        assertFalse(Emotes.get(other).stopping(), "a small drift is not a move");
        EmoteAnimator.pose(other, true, 10.5, 64, 10, t + 100);
        assertTrue(Emotes.get(other).stopping(), "walking away blends the emote out before the network stop arrives");
    }

    @Test
    void localStopRules() {
        Emotes.setOutbound((id, start) -> sent.add(String.valueOf(id)));
        EmoteRules.Input in = EmoteRules.in;
        Object level = new Object();
        String[] rules = {"moving", "jumping", "sneaking", "attacking", "using an item", "hurt", "dead", "busy", "dimension", "moved"};
        for (String rule : rules) {
            reset(in, level);
            assertNull(EmoteRules.tick(self), "nothing playing: nothing to stop");
            Emotes.playLocal(self, EmoteLibrary.GROOVE);
            assertNull(EmoteRules.tick(self), "standing still keeps dancing");
            switch (rule) {
                case "moving" -> in.moving = true;
                case "jumping" -> in.jumping = true;
                case "sneaking" -> in.sneaking = true;
                case "attacking" -> in.attacking = true;
                case "using an item" -> in.usingItem = true;
                case "hurt" -> in.hurtTime = 10;
                case "dead" -> in.dead = true;
                case "busy" -> in.busy = true;
                case "dimension" -> in.level = new Object();
                default -> in.x += 0.5;
            }
            assertEquals(rule, EmoteRules.tick(self));
            assertTrue(Emotes.get(self).stopping(), rule + " blends the emote out (not a cut)");
            assertNull(EmoteRules.tick(self), "once stopping, nothing more to do");
            Emotes.remove(self);
        }
        assertEquals(rules.length * 2, sent.size(), "each start and each stop went to the network side");
        assertEquals("null", sent.get(1));
    }

    private static void reset(EmoteRules.Input in, Object level) {
        in.moving = in.jumping = in.sneaking = in.attacking = in.usingItem = in.dead = in.busy = false;
        in.hurtTime = 0;
        in.level = level;
        in.x = in.y = in.z = 0;
        EmoteRules.tick(null);
    }

    @Test
    void samplingAllocatesNothing() {
        var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        Emotes.onRemote(other, EmoteLibrary.GROOVE, 0);
        long start = Emotes.get(other).startMs();
        for (int i = 0; i < 2000; i++) EmoteAnimator.pose(other, true, 0, 0, 0, start + i * 7.0); // warm up
        long before = threads.getCurrentThreadAllocatedBytes(), t0 = System.nanoTime();
        float sum = 0;
        for (int i = 0; i < 1000; i++) sum += EmoteAnimator.pose(other, true, 0, 0, 0, start + 20_000 + i * 7.0).v[ch(RIGHT_ARM, RX)];
        long allocated = threads.getCurrentThreadAllocatedBytes() - before, nanos = System.nanoTime() - t0;
        assertTrue(allocated < 1000, "1000 sampled frames allocated " + allocated + " bytes (under a byte a frame: only the measuring itself)");
        assertTrue(nanos / 1000 < 50_000, "1000 frames took " + nanos / 1000 + " us");
        assertNotEquals(0, sum);
        assertNull(EmoteAnimator.pose(self, true, 0, 0, 0), "a player who is not emoting is just a lookup");
    }

    @Test
    void otherPlayersStayVanillaWhenCosmeticsHidesThem() {
        var cosmetics = (com.thelads.core.modules.CosmeticsModule) com.thelads.core.config.ModuleManager.getInstance().getModule("Cosmetics");
        Emotes.onRemote(other, EmoteLibrary.GROOVE, 1000);
        Emotes.playLocal(self, EmoteLibrary.GROOVE);
        long t = System.currentTimeMillis() + 1000;
        try {
            cosmetics.showOthers.set(false);
            assertNull(EmoteAnimator.pose(other, true, 0, 0, 0, t), "\"Show other players' emotes\" off: other players are not posed");
            assertNotNull(EmoteAnimator.pose(self, false, 0, 0, 0, t), "the local player still dances");
            cosmetics.showOthers.set(true);
            assertNotNull(EmoteAnimator.pose(other, true, 0, 0, 0, t), "on again: other players dance");
        } finally {
            cosmetics.showOthers.set(true);
        }
    }

    @Test
    void wheelPicksBySlotDirection() {
        EmoteWheel wheel = new EmoteWheel(1000, new String[] {EmoteLibrary.GROOVE, null, null, null, null, null, null, null});
        assertEquals(0, wheel.hovered(0, -50), "straight up is the first slot (Groove)");
        assertEquals(0, wheel.hovered(15, -200), "pointing past the ring still picks by direction");
        assertEquals(2, wheel.hovered(60, 0));
        assertEquals(-1, wheel.hovered(3, 3), "the middle picks nothing");
        assertEquals(EmoteLibrary.GROOVE, wheel.release(1100, 0, -50), "release over Groove plays it");
        assertNull(wheel.release(1100, 0, 0), "a quick tap leaves the wheel open");
        assertEquals("", wheel.release(1400, 0, 0), "a held key released in the middle closes it");
        assertEquals("", wheel.release(1400, 60, 0), "an empty slot plays nothing");
        assertNull(wheel.click(60, 0), "clicking an empty slot keeps the wheel open");
        assertEquals("", wheel.click(300, 300), "a click outside closes it");
        assertEquals(EmoteLibrary.GROOVE, wheel.click(0, -60));
    }

    /** A nudge adds a smooth bump of its height around its beat, nothing outside its half width, and runs over the wrap. */
    @Test
    void nudgeBumpsOneChannelAndWraps() {
        Emote emote = new Emote.Builder("lads:test", "Test", 60, 4).nudge(ch(HEAD, X), 0, 2, 1).nudge(ch(HEAD, RY), 2, 90, .5f).build();
        float[] v = new float[CHANNELS];
        double[][] expected = {{0, 2, 0}, {500, 1, 0}, {3500, 1, 0}, {1000, 0, 0}, {2000, 0, Math.PI / 2}, {2250, 0, Math.PI / 4},
            {2500, 0, 0}};
        for (double[] e : expected) {
            emote.sample(e[0], v);
            assertEquals(e[1], v[ch(HEAD, X)], 1e-4, "pixels at " + e[0] + " ms");
            assertEquals(e[2], v[ch(HEAD, RY)], 1e-4, "radians at " + e[0] + " ms");
        }
    }

    /** Frames for tools/emote-preview (front, side and first-person drawings of the dance while it is tuned). */
    @Test
    void writesPreviewFrames() throws Exception {
        for (String id : EmoteLibrary.ids()) {
            Emote emote = EmoteLibrary.get(id);
            float[] v = new float[CHANNELS];
            StringBuilder json = new StringBuilder("{\"periodMs\":" + emote.periodMs + ",\"frames\":[");
            for (int f = 0; f <= 120; f++) {
                emote.sample(f * emote.periodMs / 60, v);
                json.append(f == 0 ? "[" : ",[");
                for (int c = 0; c < CHANNELS; c++) json.append(c == 0 ? "" : ",").append(String.format(Locale.ROOT, "%.4f", v[c]));
                json.append(']');
            }
            String name = emote.id.substring(emote.id.indexOf(':') + 1);
            Path out = Path.of("build", "emote-preview", name + ".json");
            Files.createDirectories(out.getParent());
            Files.writeString(out, json.append("]}").toString());
        }
    }
}
