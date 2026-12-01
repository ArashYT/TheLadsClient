package com.thelads.core.client.cosmetics.anim;

import static com.thelads.core.client.cosmetics.anim.Emote.*;

import java.util.Locale;

/** QA only: pose lines and distances for the all-emotes and wearables sweep (LADS_QA_EMOTE=all) the same on every version. */
public final class EmoteQaLog {
    private EmoteQaLog() {}

    private static double deg(EmotePose pose, int part, int axis) { return Math.toDegrees(pose.v[ch(part, axis)]); }

    /** One pose in degrees (what the renderer applies, before the weight). */
    public static String line(EmotePose pose) {
        if (pose == null) return "no pose";
        return String.format(Locale.ROOT, "weight %.2f, body rx %.1f, head ry %.1f, rarm rx/rz %.1f/%.1f, larm rx/rz %.1f/%.1f, rleg rx %.1f, lleg rx %.1f",
            pose.weight, deg(pose, BODY, RX), deg(pose, HEAD, RY), deg(pose, RIGHT_ARM, RX), deg(pose, RIGHT_ARM, RZ),
            deg(pose, LEFT_ARM, RX), deg(pose, LEFT_ARM, RZ), deg(pose, RIGHT_LEG, RX), deg(pose, LEFT_LEG, RX));
    }

    /** A copy of the pose channels (EmoteAnimator reuses one pose per player), or null. */
    public static float[] snapshot(EmotePose pose) { return pose == null ? null : pose.v.clone(); }

    /** Sum of the channel differences in radians: how far the animation moved between two snapshots. */
    public static double distance(float[] a, float[] b) {
        if (a == null || b == null) return 0;
        double sum = 0;
        for (int i = 0; i < a.length; i++) sum += Math.abs(a[i] - b[i]);
        return sum;
    }
}
