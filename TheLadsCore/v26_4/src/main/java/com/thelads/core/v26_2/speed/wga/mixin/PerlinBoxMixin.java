package com.thelads.core.v26_2.speed.wga.mixin;

import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.thelads.core.perf.speed.wga.GradientGrid;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.wga.NoiseBoxes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.synth.GradientNoise;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The game's gradient noise, a box at a time, see {@link NoiseBoxes}. */
@SpeedMixin(feature = "worldgen.density", rivals = {"c2me", "noisium", "lithium"})
@Mixin(PerlinNoise.class)
abstract class PerlinBoxMixin extends GradientNoise {
    /** Made on first use; two threads making it at once make the same one. */
    @Unique private GradientGrid lads$speed$wga$perlin;
    @Unique private int lads$speed$wga$perlinBoxes;

    private PerlinBoxMixin(RandomSource random) {
        super(random);
    }

    @Inject(method = "addToVolume", at = @At("HEAD"), cancellable = true)
    private void lads$speed$wga$perlinAdd(
        DensityBuffer buffer, DensityVolume volume, double xzScale, double yScale, float amplitude, CallbackInfo ci,
        @Share("expected") LocalRef<float[]> expected
    ) {
        if (!NoiseBoxes.on() || this.getClass() != (Object) PerlinNoise.class) return;
        GradientGrid grid = lads$speed$wga$perlin;
        if (grid == null) {
            lads$speed$wga$perlin = grid = GradientGrid.plain(this.perms, this.offsetX, this.offsetY, this.offsetZ);
        }
        if (lads$speed$wga$perlinBoxes++ % NoiseBoxes.CHECK_EVERY == 0) {
            expected.set(NoiseBoxes.expect(grid, buffer, volume, xzScale, yScale, amplitude));
        } else if (NoiseBoxes.add(grid, buffer, volume, xzScale, yScale, amplitude)) {
            ci.cancel();
        }
    }

    @Inject(method = "addToVolume", at = @At("TAIL"))
    private void lads$speed$wga$perlinCompare(
        DensityBuffer buffer, DensityVolume volume, double xzScale, double yScale, float amplitude, CallbackInfo ci,
        @Share("expected") LocalRef<float[]> expected
    ) {
        if (expected.get() != null) NoiseBoxes.compare(expected.get(), buffer);
    }
}
