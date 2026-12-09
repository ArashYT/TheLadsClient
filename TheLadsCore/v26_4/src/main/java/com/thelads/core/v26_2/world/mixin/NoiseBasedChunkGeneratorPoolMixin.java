package com.thelads.core.v26_2.world.mixin;

import com.thelads.core.v26_2.world.MaterialBufferPool26;
import com.thelads.core.v26_2.world.WorldGenGate;
import net.minecraft.core.Holder;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Set;

/**
 * B11 W3a: Opens and closes a thread-local {@code DensityBufferPool} scope around
 * {@code NoiseBasedChunkGenerator.buildTerrain} on the integrated server so
 * {@code MaterialRuleContext} 3D/2D buffers are pooled instead of heap-allocated per chunk.
 *
 * <p>Kill switch: {@code -Dlads.wg.materialPool=false}.
 */
@Mixin(NoiseBasedChunkGenerator.class)
public abstract class NoiseBasedChunkGeneratorPoolMixin {
    @Unique
    private static final ThreadLocal<Boolean> LADS_ENTERED = ThreadLocal.withInitial(() -> Boolean.FALSE);

    @Inject(
            method = "buildTerrain(Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/world/level/levelgen/blending/Blender;Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/server/level/WorldGenRegion;Ljava/util/Set;Lnet/minecraft/world/level/levelgen/NoiseSettings;)Lnet/minecraft/world/level/chunk/ChunkAccess;",
            at = @At("HEAD"))
    private void lads$enterMaterialBufferPool(
            ChunkAccess chunk,
            Blender blender,
            RandomState randomState,
            StructureManager structureManager,
            WorldGenRegion region,
            Set<Holder<Biome>> possibleBiomes,
            NoiseSettings noiseSettings,
            CallbackInfoReturnable<ChunkAccess> cir) {
        boolean entered = WorldGenGate.isIntegratedServer(region) && MaterialBufferPool26.enter();
        LADS_ENTERED.set(entered);
    }

    @Inject(
            method = "buildTerrain(Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/world/level/levelgen/blending/Blender;Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/server/level/WorldGenRegion;Ljava/util/Set;Lnet/minecraft/world/level/levelgen/NoiseSettings;)Lnet/minecraft/world/level/chunk/ChunkAccess;",
            at = @At("RETURN"))
    private void lads$exitMaterialBufferPool(
            ChunkAccess chunk,
            Blender blender,
            RandomState randomState,
            StructureManager structureManager,
            WorldGenRegion region,
            Set<Holder<Biome>> possibleBiomes,
            NoiseSettings noiseSettings,
            CallbackInfoReturnable<ChunkAccess> cir) {
        boolean entered = LADS_ENTERED.get();
        if (entered) {
            LADS_ENTERED.set(Boolean.FALSE);
            MaterialBufferPool26.exit(true);
        }
    }
}
