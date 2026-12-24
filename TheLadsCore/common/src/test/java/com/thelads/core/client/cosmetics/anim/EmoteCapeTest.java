package com.thelads.core.client.cosmetics.anim;

import static com.thelads.core.client.cosmetics.anim.Emote.*;
import static org.junit.jupiter.api.Assertions.*;

import com.thelads.core.modules.CosmeticsModule;
import org.junit.jupiter.api.Test;

class EmoteCapeTest {
    private static EmotePose pose(Emote emote) {
        EmotePose pose = new EmotePose();
        pose.emote = emote;
        pose.weight = 1;
        return pose;
    }

    private static void step(EmotePose pose, double ms) {
        pose.emote.sample(ms, pose.v);
        pose.cape.update(pose, ms);
    }

    /** Is this cape-frame point (x across, y down the back, z away from the hinge) inside the torso or a leg? Own maths, not EmoteCape's. */
    private static boolean inside(EmotePose p, double x, double y, double z) {
        double[] torso = {x, y, z + 2};
        if (Math.abs(torso[0]) < 4 && torso[1] > 0.1 && torso[1] < 12 && Math.abs(torso[2]) < 1.9) return true;
        double[] model = turn(torso, p.v[ch(BODY, RX)], p.v[ch(BODY, RY)], p.v[ch(BODY, RZ)]);
        for (int a = 0; a < 3; a++) model[a] += p.pos(BODY, a, 0);
        for (int leg = RIGHT_LEG; leg <= LEFT_LEG; leg++) {
            double[] d = new double[3];
            for (int a = 0; a < 3; a++) d[a] = model[a] - p.pos(leg, a, rest(leg, a));
            // undo Rz, then Ry, then Rx
            double[] l = turn(turn(turn(d, 0, 0, -p.v[ch(leg, RZ)]), 0, -p.v[ch(leg, RY)], 0), -p.v[ch(leg, RX)], 0, 0);
            if (Math.abs(l[0]) < 1.9 && l[1] > 0.1 && l[1] < 11.9 && Math.abs(l[2]) < 1.9) return true;
        }
        return false;
    }

    /** Rz * Ry * Rx applied to p. */
    private static double[] turn(double[] p, double rx, double ry, double rz) {
        double y = p[1] * Math.cos(rx) - p[2] * Math.sin(rx), z = p[1] * Math.sin(rx) + p[2] * Math.cos(rx);
        double x = p[0] * Math.cos(ry) + z * Math.sin(ry), z2 = -p[0] * Math.sin(ry) + z * Math.cos(ry);
        return new double[] {x * Math.cos(rz) - y * Math.sin(rz), x * Math.sin(rz) + y * Math.cos(rz), z2};
    }

    @Test void neitherCapeEverCutsTheBodyInAnyEmote() {
        for (String id : EmoteLibrary.ids()) {
            EmotePose p = pose(EmoteLibrary.get(id));
            for (double ms = 0; ms < 2 * p.emote.periodMs; ms += 1000.0 / 60) {
                step(p, ms);
                double a = Math.toRadians(p.cape.angle(6));
                for (double along = 1; along <= 16; along++)
                    for (double x = -4; x <= 4; x += 2)
                        assertFalse(inside(p, x, along * Math.cos(a), along * Math.sin(a) + 0.05), id + " rigid cape at " + ms + " ms, " + along);
                for (int n : new int[] {4, 16}) {
                    float[] down = new float[n + 1], back = new float[n + 1];
                    for (int i = 0; i <= n; i++) down[i] = i * 16f / n;
                    p.cape.drape(down, back, n, 1);
                    for (int i = 0; i < n; i++)
                        for (double t = 0.5; t <= 1; t += 0.5)
                            for (double x = -4; x <= 4; x += 2)
                                assertFalse(inside(p, x, down[i] + (down[i + 1] - down[i]) * t, back[i] + (back[i + 1] - back[i]) * t + 0.05),
                                    id + " wavy cape " + n + " at " + ms + " ms, link " + i);
                }
            }
        }
    }

    @Test void liesOnABowedBackHangsUprightAndSwingsOn() {
        EmotePose p = pose(EmoteLibrary.get(EmoteLibrary.BOW));
        float period = p.emote.periodMs, most = 0, least = 180;
        for (double ms = 0; ms < 3 * period; ms += 1000.0 / 60) {
            step(p, ms);
            if (ms < period) continue;
            float a = p.cape.angle(6);
            most = Math.max(most, a);
            least = Math.min(least, a);
        }
        for (double ms = 3 * period; ms <= 3.5 * period; ms += 1000.0 / 60) step(p, ms); // the deepest point, beat 2 of 4
        assertTrue(p.cape.angle(6) < 25, "on the back, not out behind: " + p.cape.angle(6));
        assertTrue(most - least > 8, "it swings: " + least + " to " + most);
    }

    @Test void weightBlendsFromVanillas() {
        EmotePose p = pose(EmoteLibrary.get(EmoteLibrary.BOW));
        p.weight = 0;
        step(p, 0);
        assertEquals(30, p.cape.angle(30), 0.01f);
    }

    @Test void firstPersonBodyIsOnByDefaultAndShowsOnlyWhileTheEmoteDoes() {
        assertTrue(new CosmeticsModule().firstPersonBody.get());
        EmotePose p = pose(EmoteLibrary.get(EmoteLibrary.TWERK));
        assertTrue(EmoteBody.shows(p));
        p.weight = 0;
        assertFalse(EmoteBody.shows(p));
        assertFalse(EmoteBody.shows(null));
    }
}
