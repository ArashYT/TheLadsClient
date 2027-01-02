package com.thelads.core.v26_2.speed.wga;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.perf.speed.wga.GradientGrid;
import java.util.Arrays;
import net.minecraft.SharedConstants;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;

/**
 * Method by vancevoj (Antimatter), rebuilt for Lads. Between the game's noises and {@link GradientGrid}. Any trouble leaves the
 * values as they were and the work to the game's own loop.
 */
public final class NoiseBoxes {
    /** One box in this many per noise is compared with the game's loop, the first one included. */
    public static final int CHECK_EVERY = 4096;

    private NoiseBoxes() { }

    public static boolean on() {
        return SpeedFeature.WORLDGEN_DENSITY.on() && !SharedConstants.DEBUG_ENABLE_FARLANDS;
    }

    private static boolean fits(float[] values, DensityVolume volume) {
        return values.length >= volume.size();
    }

    private static GradientGrid.Box box(DensityVolume v) {
        return new GradientGrid.Box(
            v.sizeX(), v.sizeY(), v.sizeZ(), v.minBlockX(), v.minBlockY(), v.minBlockZ(), v.stepBlockX(), v.stepBlockY(), v.stepBlockZ()
        );
    }

    /** False: nothing was added, the game's loop has to do it. */
    public static boolean add(GradientGrid noise, DensityBuffer buffer, DensityVolume volume, double scaleXz, double scaleY, float strength) {
        float[] values = buffer.asArrayUnsafe();
        if (!fits(values, volume)) return false;
        noise.add(values, box(volume), scaleXz, scaleY, strength);
        return true;
    }

    /** What the buffer should hold once the game's loop is through. */
    public static float[] expect(GradientGrid noise, DensityBuffer buffer, DensityVolume volume, double scaleXz, double scaleY, float strength) {
        float[] values = buffer.asArrayUnsafe();
        if (!fits(values, volume)) return null;
        float[] copy = Arrays.copyOf(values, volume.size());
        noise.add(copy, box(volume), scaleXz, scaleY, strength);
        return copy;
    }

    public static void compare(float[] expected, DensityBuffer buffer) {
        if (!Arrays.equals(expected, 0, expected.length, buffer.asArrayUnsafe(), 0, expected.length)) {
            SpeedFeature.fail(SpeedFeature.WORLDGEN_DENSITY, new IllegalStateException("noise differs from the game's"));
        }
    }
}
