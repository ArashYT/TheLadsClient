package com.thelads.core.client.cosmetics.anim;

import static com.thelads.core.client.cosmetics.anim.Emote.*;

/**
 * The cape of an emoting player. Every version's cape hangs from the torso, which an emote tips and whose legs it moves: here the
 * cape instead swings as a pendulum in the world (gravity, a spring's lag and settle, the shoulders' motion) and is then kept clear
 * of the torso and legs as the pose has them, so it lies on a bent back, drapes over the hips and never cuts into the body.
 * <p>
 * The cape frame is the torso's, from the cape's hinge: y down the back, z away from it (pixels). An angle is measured from y towards
 * z, in degrees: vanilla's cape angle. One per EmotePose; no allocation per frame.
 */
public final class EmoteCape {
    /** Vanilla's lean at rest; the longest the cape reaches; how far it may stick out. */
    static final float REST = 6, LENGTH = 16, MAX = 120;
    /** Legs as drawn, a little fat (pants layer, leggings); the cape's half width plus that. */
    private static final float LEG_HALF = 2.5f, HALF_WIDTH = 5.5f, LEG = 12;
    private static final float SPRING = 9, DAMPING = 0.22f, STEP_MS = 8;
    private static final int POINTS = 2 * 13 * 6 + 13, HISTORY = 32;
    private final float[] py = new float[POINTS], pz = new float[POINTS];
    private int points;
    private float pitch, roll, weight;
    /** The pendulum: the cape's angle from hanging in the world, and its speed (degrees, per second). */
    private float swing = REST, speed;
    private float lastMin, hingeY, hingeZ, velY, velZ;
    private double last = Double.NaN;
    private final float[] past = new float[HISTORY];
    private final double[] pastAt = new double[HISTORY];
    private int newest;

    /** Samples the pose this frame and moves the cape on to {@code now} (milliseconds). */
    public void update(EmotePose pose, double now) {
        weight = pose.weight;
        float w = weight;
        float bx = pose.v[ch(BODY, RX)] * w, by = pose.v[ch(BODY, RY)] * w, bz = pose.v[ch(BODY, RZ)] * w;
        float ox = pose.pos(BODY, 0, 0), oy = pose.pos(BODY, 1, 0), oz = pose.pos(BODY, 2, 0);
        pitch = (float) Math.toDegrees(bx);
        roll = (float) Math.toDegrees(bz);
        obstacles(pose, bx, by, bz, ox, oy, oz);
        float min = Math.max(REST * (1 - w), clearance(0, 0, LENGTH));
        // the hinge in model space: the torso's back, 2 px behind its pivot
        float hy = pose.root(1) + oy - 2 * (float) Math.sin(bx), hz = pose.root(2) + oz + 2 * (float) Math.cos(bx);
        float dt = (float) (now - last);
        if (!(dt >= 0 && dt < 250)) { // first frame, or not drawn for a while: at rest
            last = now;
            swing = Math.max(REST, min + pitch);
            speed = velY = velZ = 0;
            hingeY = hy; hingeZ = hz; lastMin = min + pitch;
            for (int i = 0; i < HISTORY; i++) { past[i] = swing; pastAt[i] = now; }
            return;
        }
        if (dt < 1) return;
        last = now;
        float seconds = dt / 1000, blend = Math.min(1, dt / 40);
        velY += ((hy - hingeY) / seconds - velY) * blend;
        velZ += ((hz - hingeZ) / seconds - velZ) * blend;
        hingeY = hy; hingeZ = hz;
        // falling shoulders lift the cape (air), shoulders moving forward leave it behind
        float target = REST + clamp(velY * 0.7f - velZ * 0.9f, -20, 60);
        float floor = min + pitch, floorSpeed = (floor - lastMin) / seconds;
        lastMin = floor;
        for (float left = dt; left > 0; left -= STEP_MS) {
            float h = Math.min(left, STEP_MS) / 1000;
            speed += (SPRING * SPRING * (target - swing) - 2 * DAMPING * SPRING * speed) * h;
            swing += speed * h;
        }
        if (swing < floor) { // the body pushes it: it takes the body's speed, so it is flung and settles back
            swing = floor;
            speed = Math.max(speed, clamp(floorSpeed, 0, 360));
        }
        if (swing > pitch + MAX) { swing = pitch + MAX; speed = Math.min(speed, 0); }
        newest = (newest + 1) % HISTORY;
        past[newest] = swing;
        pastAt[newest] = now;
    }

    /** The points the cape must stay outside of, in the cape frame: the back of the torso and both legs' surfaces. */
    private void obstacles(EmotePose pose, float bx, float by, float bz, float ox, float oy, float oz) {
        points = 0;
        for (int y = 0; y <= 12; y++) add(y, 0);
        float w = pose.weight;
        float cx = cos(bx), sx = sin(bx), cy = cos(by), sy = sin(by), cz = cos(bz), sz = sin(bz);
        for (int part = RIGHT_LEG; part <= LEFT_LEG; part++) {
            float rx = pose.v[ch(part, RX)] * w, ry = pose.v[ch(part, RY)] * w, rz = pose.v[ch(part, RZ)] * w;
            float lcx = cos(rx), lsx = sin(rx), lcy = cos(ry), lsy = sin(ry), lcz = cos(rz), lsz = sin(rz);
            float lx = pose.pos(part, 0, rest(part, 0)), ly = pose.pos(part, 1, rest(part, 1)), lz = pose.pos(part, 2, rest(part, 2));
            for (int y = 0; y <= LEG; y++)
                for (int i = 0; i < 6; i++) {
                    float x = (i % 3 - 1) * LEG_HALF, z = i < 3 ? -LEG_HALF : LEG_HALF;
                    // the leg as Minecraft turns it (Rz * Ry * Rx) about its pivot ...
                    float y1 = y * lcx - z * lsx, z1 = y * lsx + z * lcx;
                    float x2 = x * lcy + z1 * lsy, z2 = -x * lsy + z1 * lcy;
                    float mx = lx + x2 * lcz - y1 * lsz - ox, my = ly + x2 * lsz + y1 * lcz - oy, mz = lz + z2 - oz;
                    // ... then back through the torso's rotation into the torso's frame
                    float ux = mx * cz + my * sz, uy = -mx * sz + my * cz;
                    float vx = ux * cy - mz * sy, vz = ux * sy + mz * cy;
                    float ty = uy * cx + vz * sx, tz = -uy * sx + vz * cx;
                    if (Math.abs(vx) <= HALF_WIDTH) add(ty, tz - 2);
                }
        }
    }

    private void add(float y, float z) {
        py[points] = y;
        pz[points++] = z;
    }

    /** The smallest angle at which a piece of cape {@code length} long starting at (y, z) stays outside the body. */
    float clearance(float y, float z, float length) {
        float min = -180, far = (length + 0.75f) * (length + 0.75f);
        for (int i = 0; i < points; i++) {
            float dy = py[i] - y, dz = pz[i] - z, r = dy * dy + dz * dz;
            if (r < 0.16f || r > far) continue;
            float angle = (float) Math.toDegrees(Math.atan2(dz, dy));
            if (angle > min && angle < 135) min = angle;
        }
        return Math.min(min, MAX);
    }

    /** The torso-frame angle the pendulum had {@code agoMs} ago. */
    private float hanging(float agoMs) {
        int i = newest;
        for (int n = 1; n < HISTORY && pastAt[newest] - pastAt[i] < agoMs; n++) i = (i + HISTORY - 1) % HISTORY;
        return past[i] - pitch;
    }

    /** The rigid cape's angle: vanilla's {@code vanilla} blended into the emote's by the pose's weight, never into the body. */
    public float angle(float vanilla) {
        float emote = hanging(0);
        return Math.max(vanilla + (emote - vanilla) * weight, clearance(0, 0, LENGTH));
    }

    /** The rigid cape's sideways roll (degrees): back towards level as the torso rolls, blended from vanilla's. */
    public float roll(float vanilla) { return vanilla + (-0.5f * roll - vanilla) * weight; }

    public float weight() { return weight; }

    /**
     * Bends a segmented cape (WavyCape): joints 0..n, {@code down} and {@code back} in pixels in the cape frame, joint 0 the hinge.
     * Each link blends from the rope's own angle into the pendulum's (lower links a little later: a wave), curves rather than folds
     * over the hips, and clears the body.
     */
    public void drape(float[] down, float[] back, int n, float weight) {
        float link = LENGTH / n, previous = 0, fromDown = down[0], fromBack = back[0];
        for (int i = 0; i < n; i++) {
            float dd = down[i + 1] - fromDown, db = back[i + 1] - fromBack;
            fromDown = down[i + 1];
            fromBack = back[i + 1];
            float angle = (float) Math.toDegrees(Math.atan2(db, dd));
            angle += (hanging(150f * i / n) - angle) * weight;
            if (i > 0) angle = Math.max(angle, previous - 140f / n);
            angle = Math.min(MAX, Math.max(angle, clearance(down[i], back[i], link)));
            previous = angle;
            down[i + 1] = down[i] + link * cos((float) Math.toRadians(angle));
            back[i + 1] = back[i] + link * sin((float) Math.toRadians(angle));
        }
    }

    private static float cos(float a) { return (float) Math.cos(a); }
    private static float sin(float a) { return (float) Math.sin(a); }
    private static float clamp(float v, float min, float max) { return v < min ? min : v > max ? max : v; }
}
