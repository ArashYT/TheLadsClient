package com.thelads.core.v26_2.speed.wga.mixin;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.wga.ClimateLayers;
import com.thelads.core.v26_2.speed.wga.ColumnBiomes;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Gives a chunk its biomes by the column, see {@link ColumnBiomes}. */
@SpeedMixin(feature = "worldgen.biomes", rivals = {"c2me", "noisium", "lithium", "terrablender", "biolith"})
@Mixin(MultiNoiseBiomeSource.class)
abstract class ColumnBiomesMixin {
    @Unique private volatile ClimateLayers lads$speed$wga$layers;

    @Shadow
    private Climate.ParameterList<Holder<Biome>> parameters() { throw new AssertionError(); }

    @Inject(method = "createResolverForChunk", at = @At("HEAD"), cancellable = true)
    private void lads$speed$wga$byColumn(
        Climate.Sampler sampler, int minX, int minY, int minZ, int sizeX, int sizeY, int sizeZ, CallbackInfoReturnable<NoiseBiomeResolver> cir
    ) {
        if (!SpeedFeature.WORLDGEN_BIOMES.on()) return;
        MultiNoiseBiomeSource self = (MultiNoiseBiomeSource) (Object) this;
        if (self.getClass() != MultiNoiseBiomeSource.class) return;
        try {
            NoiseBiomeResolver resolver = ColumnBiomes.of(
                self, lads$speed$wga$layersOf(this.parameters()), sampler, minX, minY, minZ, sizeX, sizeY, sizeZ
            );
            if (resolver != null) cir.setReturnValue(resolver);
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.WORLDGEN_BIOMES, t);
        }
    }

    @Unique
    private ClimateLayers lads$speed$wga$layersOf(Climate.ParameterList<Holder<Biome>> list) throws ReflectiveOperationException {
        ClimateLayers known = lads$speed$wga$layers;
        if (known != null && known.isOf(list)) return known;
        synchronized (this) {
            known = lads$speed$wga$layers;
            if (known == null || !known.isOf(list)) lads$speed$wga$layers = known = ClimateLayers.read(list);
            return known;
        }
    }
}
