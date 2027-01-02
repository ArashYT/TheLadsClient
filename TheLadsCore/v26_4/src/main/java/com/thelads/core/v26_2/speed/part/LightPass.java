package com.thelads.core.v26_2.speed.part;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.perf.speed.part.PassMemo;
import com.thelads.core.perf.speed.simb.Sample;
import net.minecraft.core.BlockPos;

/**
 * The light of the blocks that particles sit in, kept while one frame's particles are collected. Nothing changes the
 * world's light during that time, so the second particle in a block gets what the first one got.
 */
public final class LightPass {
    public static final Sample CHECK = new Sample(512, 4096);
    private static final PassMemo MEMO = new PassMemo();
    private static Thread owner;
    private static Object world;

    private LightPass() {}

    /** @return whether the caller has to {@link #close()} it */
    public static boolean open(Object level) {
        if (level == null || owner != null || !SpeedFeature.PARTICLES_LIGHT.on()) return false;
        MEMO.begin();
        world = level;
        owner = Thread.currentThread();
        return true;
    }

    public static void close() {
        owner = null;
        world = null;
    }

    /** Only the thread and the world of the pass, and only blocks whose packed position is theirs alone. */
    public static boolean covers(Object level, BlockPos pos) {
        return owner == Thread.currentThread() && world == level && SpeedFeature.PARTICLES_LIGHT.on()
                && pos.getY() >= -2048 && pos.getY() < 2048
                && Math.abs((long) pos.getX()) < 1 << 25 && Math.abs((long) pos.getZ()) < 1 << 25;
    }

    public static boolean known(BlockPos pos) { return MEMO.find(pos.asLong()); }

    /** After {@link #known} said yes. */
    public static int light() { return MEMO.value(); }

    public static void keep(BlockPos pos, int light) { MEMO.put(pos.asLong(), light); }
}
