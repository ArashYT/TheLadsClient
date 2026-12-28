package com.thelads.core.v26_2.mcopt.gen.mixin;

import net.minecraft.core.Holder;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.CachedChunkBiomeResolver;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * All blocks of an interpolation cell share the same 8 corners, and each squared distance term has only 4 possible values per
 * corner and axis. Work those out once per cell; the sums, their order and the comparison stay as they were.
 * Runs on the world generation thread that owns the resolver (one resolver per chunk).
 */
@Mixin(CachedChunkBiomeResolver.class)
public abstract class BiomeZoomMixin {
    @Shadow @Final private Holder<Biome>[] noiseBiomes;
    @Shadow @Final private double[] fiddle;
    @Shadow @Final private int minQuartX;
    @Shadow @Final private int minQuartY;
    @Shadow @Final private int minQuartZ;

    @Shadow private int getIndex(int quartX, int quartY, int quartZ) { throw new AssertionError(); }

    /** [corner * 4 + position in the cell] */
    @Unique private final double[] lads$zoomX = new double[32];
    @Unique private final double[] lads$zoomY = new double[32];
    @Unique private final double[] lads$zoomZ = new double[32];
    @Unique private final int[] lads$zoomCorner = new int[8];

    @Inject(method = "fillWithQuery", at = @At("HEAD"), cancellable = true)
    private void lads$fillCell(PalettedContainer<Holder<Biome>> newBiomes, int offsetX, int offsetY, int offsetZ,
                               int fromX, int fromY, int fromZ, int toX, int toZ, int toY, CallbackInfo ci) {
        int parentX = ((offsetX + fromX - 2) >> 2) - this.minQuartX;
        int parentY = ((offsetY + fromY - 2) >> 2) - this.minQuartY;
        int parentZ = ((offsetZ + fromZ - 2) >> 2) - this.minQuartZ;
        double[] sqX = this.lads$zoomX;
        double[] sqY = this.lads$zoomY;
        double[] sqZ = this.lads$zoomZ;
        int[] corner = this.lads$zoomCorner;
        for (int i = 0; i < 8; i++) {
            int dx = (i & 4) >> 2;
            int dy = (i & 2) >> 1;
            int dz = i & 1;
            int index = this.getIndex(parentX + dx, parentY + dy, parentZ + dz);
            corner[i] = index;
            for (int p = 0; p < 4; p++) {
                double fract = p / 4.0;
                sqX[i * 4 + p] = Mth.square((dx == 0 ? fract : fract - 1.0) + this.fiddle[3 * index]);
                sqY[i * 4 + p] = Mth.square((dy == 0 ? fract : fract - 1.0) + this.fiddle[3 * index + 1]);
                sqZ[i * 4 + p] = Mth.square((dz == 0 ? fract : fract - 1.0) + this.fiddle[3 * index + 2]);
            }
        }
        for (int x = fromX; x <= toX; x++) {
            int px = (offsetX + x - 2) & 3;
            for (int z = fromZ; z <= toZ; z++) {
                int pz = (offsetZ + z - 2) & 3;
                for (int y = fromY; y <= toY; y++) {
                    int py = (offsetY + y - 2) & 3;
                    int best = 0;
                    double min = Double.POSITIVE_INFINITY;
                    for (int i = 0; i < 8; i++) {
                        double next = sqX[i * 4 + px] + sqY[i * 4 + py] + sqZ[i * 4 + pz];
                        if (min > next) {
                            best = i;
                            min = next;
                        }
                    }
                    newBiomes.setUnchecked(x, y, z, this.noiseBiomes[corner[best]]);
                }
            }
        }
        ci.cancel();
    }
}
