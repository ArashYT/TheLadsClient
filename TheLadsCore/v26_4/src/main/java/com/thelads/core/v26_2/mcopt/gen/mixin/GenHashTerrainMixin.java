package com.thelads.core.v26_2.mcopt.gen.mixin;

import com.thelads.core.v26_2.mcopt.gen.GenHash;
import net.minecraft.world.level.chunk.CarvingMask;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.ChunkTerrainBuilder;
import net.minecraft.world.level.levelgen.NoiseChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChunkTerrainBuilder.class)
public abstract class GenHashTerrainMixin {
    @Inject(method = "fillChunk", at = @At("RETURN"))
    private void lads$genHashTerrain(ChunkAccess chunk, NoiseChunk noiseChunk, CarvingMask carvingMask, CallbackInfo ci) {
        GenHash.terrain(chunk);
    }
}
