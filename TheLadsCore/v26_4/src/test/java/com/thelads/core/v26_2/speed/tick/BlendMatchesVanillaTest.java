package com.thelads.core.v26_2.speed.tick;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.thelads.core.perf.speed.tick.BlendWeights;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.GaussianSampler;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class BlendMatchesVanillaTest {
    @Test
    void sameWeightsAtTheSamePointsInTheSameOrder() {
        for (Vec3 at : new Vec3[] {new Vec3(0, 0, 0), new Vec3(17.3, 64.5, -9.81), new Vec3(-1234.56, -60.01, 29999.9)}) {
            double px = at.x * 0.25 - 0.5, py = at.y * 0.25 - 0.5, pz = at.z * 0.25 - 0.5;
            int mx = Mth.floor(px), my = Mth.floor(py), mz = Mth.floor(pz), n = BlendWeights.SAMPLES;
            double[] wx = new double[n], wy = new double[n], wz = new double[n];
            BlendWeights.fill(px - mx, wx);
            BlendWeights.fill(py - my, wy);
            BlendWeights.fill(pz - mz, wz);
            int[] next = {0};
            GaussianSampler.sample(at.scale(0.25), (x, y, z, weight) -> {
                int i = next[0]++, iz = i / (n * n), ix = i / n % n, iy = i % n;
                assertEquals(mx - 2 + ix, x);
                assertEquals(my - 2 + iy, y);
                assertEquals(mz - 2 + iz, z);
                assertEquals(wx[ix] * wy[iy] * wz[iz], weight, 1e-12);
            });
            assertEquals(n * n * n, next[0]);
        }
    }
}
