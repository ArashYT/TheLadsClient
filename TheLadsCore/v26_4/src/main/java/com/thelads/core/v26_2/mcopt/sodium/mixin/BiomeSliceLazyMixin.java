package com.thelads.core.v26_2.mcopt.sodium.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

/**
 * Sodium unpacks 27 x 4096 biomes for every section it builds, but only tinted blocks ever read them. The cloned biome
 * containers never change after cloning, so they are kept and read on demand. Applied only as a whole, see SodiumMixinPlugin.
 */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.world.biome.LevelBiomeSlice", remap = false)
public abstract class BiomeSliceLazyMixin {
    @Shadow private int blockX;
    @Shadow private int blockY;
    @Shadow private int blockZ;

    /** The biome of a section that has only one, else null. */
    @SuppressWarnings("unchecked")
    @Unique private final Holder<Biome>[] lads$single = new Holder[27];
    @SuppressWarnings("unchecked")
    @Unique private final PalettedContainerRO<Holder<Biome>>[] lads$mixed = new PalettedContainerRO[27];

    @WrapOperation(method = "copySectionBiomeData", require = 0, at = @At(value = "INVOKE",
            target = "Ljava/util/Arrays;fill([Ljava/lang/Object;Ljava/lang/Object;)V"))
    @SuppressWarnings("unchecked")
    private void lads$keepDefaultBiome(Object[] values, Object biome, Operation<Void> original,
            @Local(ordinal = 0, argsOnly = true) int sectionX, @Local(ordinal = 1, argsOnly = true) int sectionY,
            @Local(ordinal = 2, argsOnly = true) int sectionZ) {
        int section = lads$section(sectionX, sectionY, sectionZ);
        lads$single[section] = (Holder<Biome>) biome;
        lads$mixed[section] = null;
    }

    @WrapOperation(method = "copySectionBiomeData", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/caffeinemc/mods/sodium/client/world/PalettedContainerROExtension;sodium$unpack([Ljava/lang/Object;)V"))
    @SuppressWarnings("unchecked")
    private void lads$keepBiomeContainer(@Coerce Object container, Object[] values, Operation<Void> original,
            @Local(ordinal = 0, argsOnly = true) int sectionX, @Local(ordinal = 1, argsOnly = true) int sectionY,
            @Local(ordinal = 2, argsOnly = true) int sectionZ) {
        int section = lads$section(sectionX, sectionY, sectionZ);
        PalettedContainerRO<Holder<Biome>> biomes = (PalettedContainerRO<Holder<Biome>>) container;
        boolean single = biomes.bitsPerEntry() == 0;
        lads$single[section] = single ? biomes.get(0, 0, 0) : null;
        lads$mixed[section] = single ? null : biomes;
    }

    /**
     * @author Lads Client
     * @reason read the kept containers; an injector would allocate a callback for every blended column
     */
    @Overwrite
    public Holder<Biome> getBiome(int x, int y, int z) {
        int relX = x - this.blockX;
        int relY = y - this.blockY;
        int relZ = z - this.blockZ;
        int section = lads$section(relX >> 4, relY >> 4, relZ >> 4);
        Holder<Biome> single = lads$single[section];
        return single != null ? single : lads$mixed[section].get(relX & 15, relY & 15, relZ & 15);
    }

    @Unique
    private static int lads$section(int sectionX, int sectionY, int sectionZ) {
        return sectionY * 9 + sectionZ * 3 + sectionX;
    }
}
