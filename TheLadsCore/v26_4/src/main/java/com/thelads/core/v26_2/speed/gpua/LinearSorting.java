package com.thelads.core.v26_2.speed.gpua;

import com.mojang.blaze3d.vertex.CompactVectorArray;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.perf.speed.gpua.RadixOrder;
import com.thelads.core.perf.speed.simb.Sample;
import java.util.Arrays;
import org.joml.Vector3f;

/**
 * A distance sorting of the game with a radix sort for large buffers; small ones and everything while the switch is off go to the
 * game's own. The game keeps some sortings forever, so the switch is asked per sort. Some sorts are compared with the game's.
 */
public final class LinearSorting implements VertexSorting {
    private static final int LARGE = 1024;
    private static final Sample CHECK = new Sample(64, 4096);

    private final VertexSorting.DistanceFunction distance;
    private final VertexSorting vanilla;

    public LinearSorting(VertexSorting.DistanceFunction distance, VertexSorting vanilla) {
        this.distance = distance;
        this.vanilla = vanilla;
    }

    @Override
    public int[] sort(CompactVectorArray points) {
        if (points.size() < LARGE || !SpeedFeature.RENDER_SORT_RADIX.on()) return vanilla.sort(points);
        int[] order;
        try {
            Vector3f point = new Vector3f();
            float[] keys = new float[points.size()];
            for (int i = 0; i < keys.length; i++) keys[i] = distance.apply(points.get(i, point));
            order = RadixOrder.descending(keys);
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.RENDER_SORT_RADIX, t);
            return vanilla.sort(points);
        }
        if (!CHECK.next()) return order;
        int[] expected = vanilla.sort(points);
        if (!Arrays.equals(order, expected)) {
            SpeedFeature.fail(SpeedFeature.RENDER_SORT_RADIX, new IllegalStateException("another order than the game for " + order.length + " quads"));
        }
        return expected;
    }
}
