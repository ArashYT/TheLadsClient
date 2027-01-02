package com.thelads.core.v26_2.speed.tick;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.perf.speed.tick.BlendWeights;
import it.unimi.dsi.fastutil.objects.Reference2DoubleArrayMap;
import java.util.Arrays;
import java.util.Set;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Holder;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttributeMap;
import net.minecraft.world.attribute.GaussianSampler;
import net.minecraft.world.attribute.SpatialAttributeInterpolator;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import org.slf4j.LoggerFactory;

/**
 * Sky, fog and music blend the biomes at 216 points around the camera, every tick, each found through its chunk. This one
 * belongs to an interpolator and remembers where it looked last. Same place and same biome data: the blend stands. One biome
 * in every section around: that one is the blend. Otherwise the same points are weighed in the same order, with the few
 * sections fetched once. Biome data that comes from the server is always a new container, so "same container" is enough.
 */
public final class BiomeBlend {
    private static final int S = BlendWeights.SAMPLES;
    /** Every how many ticks a result is compared with vanilla's. */
    private static final int PROVE_EVERY = 128;

    private static Boolean free;
    private static int samples;
    private static boolean proving;

    private final Object[] seen = new Object[27];
    private final double[] wx = new double[S], wy = new double[S], wz = new double[S];
    private Vec3 place;

    /** Gives an interpolator's blend to the check. */
    public interface Blend {
        Reference2DoubleArrayMap<EnvironmentAttributeMap> lads$speed$tick$weights();
    }

    /** The blend was changed by someone else. */
    public void forget() {
        if (place == null) return;
        place = null;
        Arrays.fill(seen, null);
    }

    /** True: {@code weights} holds vanilla's blend for {@code at}. False: vanilla has to make it. */
    public boolean sample(ClientLevel level, Vec3 at, Reference2DoubleArrayMap<EnvironmentAttributeMap> weights) {
        if (proving || !SpeedFeature.TICK_BIOMES.on()) return false;
        try {
            if (!free() || !blend(level, at, weights)) return false;
            if (samples++ % PROVE_EVERY == 0) prove(level, at, weights);
            return true;
        } catch (Throwable t) {
            place = null;
            Arrays.fill(seen, null);
            SpeedFeature.fail(SpeedFeature.TICK_BIOMES, t);
            return false; // vanilla starts by clearing the weights
        }
    }

    private static boolean free() {
        if (free == null) {
            String hook = OtherHooks.in(SpatialAttributeInterpolator.class, Set.of("sampleBiomes", "accumulate", "clear"));
            if (hook == null) hook = OtherHooks.in(GaussianSampler.class, Set.of("sample"));
            if (hook == null) hook = OtherHooks.in(ClientLevel.class, Set.of("getBiome"));
            if (hook == null) hook = OtherHooks.in(Level.class, Set.of("getBiome"));
            if (hook == null) hook = OtherHooks.in(LevelReader.class, Set.of("getBiome"));
            if (hook == null) hook = OtherHooks.in(ChunkAccess.class, Set.of("getBiome"));
            if (hook == null) hook = OtherHooks.in(LevelChunk.class, Set.of("getBiome"));
            if (hook != null) LoggerFactory.getLogger("TheLadsCore").info("Lads speed: tick.biomes left to vanilla, hooked by {}", hook);
            free = hook == null;
        }
        return free;
    }

    @SuppressWarnings("unchecked")
    private boolean blend(ClientLevel level, Vec3 at, Reference2DoubleArrayMap<EnvironmentAttributeMap> weights) {
        // In steps of four blocks, and half a step back, as vanilla does.
        double px = at.x * 0.25 - 0.5, py = at.y * 0.25 - 0.5, pz = at.z * 0.25 - 0.5;
        int mx = Mth.floor(px), my = Mth.floor(py), mz = Mth.floor(pz);
        // The block a first sample stands for; the others follow 4 blocks apart, so each axis meets at most 3 sections.
        int x0 = (mx - 2) * 4 + 2, y0 = (my - 2) * 4 + 2, z0 = (mz - 2) * 4 + 2, last = (S - 1) * 4;
        int minY = level.getMinY(), maxY = level.getMaxY();
        int sx = x0 >> 4, sz = z0 >> 4, sy = Math.clamp(y0, minY, maxY) >> 4;
        int ex = x0 + last >> 4, ez = z0 + last >> 4, ey = Math.clamp(y0 + last, minY, maxY) >> 4;

        boolean same = at.equals(place) && !weights.isEmpty(), one = true;
        place = null; // until this blend is complete
        Holder<Biome> only = null;
        for (int cx = sx; cx <= ex; cx++) for (int cz = sz; cz <= ez; cz++) {
            ChunkAccess chunk = level.getChunk(cx, cz, ChunkStatus.BIOMES, false);
            if (chunk == null || chunk.getClass() != LevelChunk.class) {
                Arrays.fill(seen, null);
                return false;
            }
            for (int cy = sy; cy <= ey; cy++) {
                PalettedContainerRO<Holder<Biome>> biomes = chunk.getSection(chunk.getSectionIndexFromSectionY(cy)).getBiomes();
                int i = slot(cx - sx, cy - sy, cz - sz);
                if (seen[i] != biomes) same = false;
                seen[i] = biomes;
                if (!one) continue;
                Holder<Biome> biome = biomes.bitsPerEntry() == 0 ? biomes.get(0, 0, 0) : null;
                if (only == null) only = biome;
                one = biome != null && biome == only;
            }
        }
        if (!same) {
            weights.clear();
            if (one) {
                weights.put(only.value().getAttributes(), 4096.0); // a single biome is used as it is, whatever it weighs
            } else {
                BlendWeights.fill(px - mx, wx);
                BlendWeights.fill(py - my, wy);
                BlendWeights.fill(pz - mz, wz);
                // The order decides how the biomes are blended into each other: z, then x, then y.
                for (int z = 0; z < S; z++) {
                    int bz = z0 + z * 4;
                    for (int x = 0; x < S; x++) {
                        int bx = x0 + x * 4;
                        for (int y = 0; y < S; y++) {
                            int by = Math.clamp(y0 + y * 4, minY, maxY);
                            var biomes = (PalettedContainerRO<Holder<Biome>>) seen[slot((bx >> 4) - sx, (by >> 4) - sy, (bz >> 4) - sz)];
                            weights.mergeDouble(biomes.get(bx & 15, by & 15, bz & 15).value().getAttributes(),
                                    wx[x] * wy[y] * wz[z], Double::sum);
                        }
                    }
                }
            }
        }
        place = at;
        return true;
    }

    private static int slot(int x, int y, int z) {
        return (x * 3 + z) * 3 + y;
    }

    private static void prove(ClientLevel level, Vec3 at, Reference2DoubleArrayMap<EnvironmentAttributeMap> weights) {
        Reference2DoubleArrayMap<EnvironmentAttributeMap> vanilla;
        proving = true;
        try {
            vanilla = ((Blend) new SpatialAttributeInterpolator().sampleBiomes(level, at)).lads$speed$tick$weights();
        } finally {
            proving = false;
        }
        boolean right = Arrays.equals(vanilla.keySet().toArray(), weights.keySet().toArray());
        if (right && vanilla.size() > 1) {
            for (EnvironmentAttributeMap source : vanilla.keySet()) {
                if (Math.abs(vanilla.getDouble(source) - weights.getDouble(source)) > 1e-9) right = false;
            }
        }
        if (!right) throw new IllegalStateException("another blend than vanilla's at " + at);
    }
}
