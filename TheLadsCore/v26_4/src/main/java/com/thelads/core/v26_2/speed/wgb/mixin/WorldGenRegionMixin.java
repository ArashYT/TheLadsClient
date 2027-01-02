package com.thelads.core.v26_2.speed.wgb.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.wgb.RegionFit;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.attribute.EnvironmentAttributeReader;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStep;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The chunk being made and the eight around it are at hand without the status checks (they passed once, in the constructor),
 * and the list of every biome's attributes is only made when something asks for it.
 */
@SpeedMixin(feature = "worldgen.region", rivals = {"c2me", "noisium", "noisiumed", "moonrise", "vmp", "lithium"})
@Mixin(WorldGenRegion.class)
public abstract class WorldGenRegionMixin {
    @Shadow @Final private StaticCache2D<ChunkAccess> cache;
    @Shadow @Final private ChunkStep generatingStep;
    @Shadow @Final private int centerChunkX;
    @Shadow @Final private int centerChunkZ;
    @Shadow @Final private int writeRadius;
    @Shadow @Final @Mutable private EnvironmentAttributeSystem environmentAttributes;

    /** The 3x3 chunks by {@code (dx + 1) * 3 + dz + 1}; no entry where the game would refuse or has none. */
    @Unique private ChunkAccess[] lads$speed$wgb$near;
    @Unique private boolean lads$speed$wgb$late;

    @WrapOperation(method = "<init>", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/attribute/EnvironmentAttributeSystem$Builder;addStaticLayers(Lnet/minecraft/world/level/LevelAccessor;)Lnet/minecraft/world/attribute/EnvironmentAttributeSystem$Builder;"))
    private EnvironmentAttributeSystem.Builder lads$speed$wgb$attributesLater(
            EnvironmentAttributeSystem.Builder builder, LevelAccessor region, Operation<EnvironmentAttributeSystem.Builder> original) {
        if (!RegionFit.region()) return original.call(builder, region);
        this.lads$speed$wgb$late = true;
        return builder;
    }

    @Inject(method = "environmentAttributes", at = @At("HEAD"))
    private void lads$speed$wgb$attributesNow(CallbackInfoReturnable<EnvironmentAttributeReader> cir) {
        if (!this.lads$speed$wgb$late) return;
        this.environmentAttributes = EnvironmentAttributeSystem.builder().addStaticLayers((LevelAccessor) (Object) this).build();
        this.lads$speed$wgb$late = false;
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void lads$speed$wgb$gather(CallbackInfo ci) {
        if (!RegionFit.region()) return;
        int radius = Math.min(1, this.generatingStep.directDependencies().size() - 1);
        ChunkAccess[] near = new ChunkAccess[9];
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                int x = this.centerChunkX + dx, z = this.centerChunkZ + dz;
                if (this.cache.contains(x, z)) near[(dx + 1) * 3 + dz + 1] = this.cache.get(x, z);
            }
        }
        this.lads$speed$wgb$near = near;
    }

    /** The chunk {@code radius} or less away, or null to ask the game. */
    @Unique
    private ChunkAccess lads$speed$wgb$at(int chunkX, int chunkZ, int radius) {
        ChunkAccess[] near = this.lads$speed$wgb$near;
        if (near == null) return null;
        int dx = chunkX - this.centerChunkX, dz = chunkZ - this.centerChunkZ;
        if (dx < -radius || dx > radius || dz < -radius || dz > radius) return null;
        return near[(dx + 1) * 3 + dz + 1];
    }

    /** Only chunks the game does not warn about: the middle one, and the others when this step may write to them. */
    @Unique
    private ChunkAccess lads$speed$wgb$at(BlockPos pos) {
        return this.lads$speed$wgb$at(pos.getX() >> 4, pos.getZ() >> 4, this.writeRadius >= 1 ? 1 : 0);
    }

    @WrapMethod(method = "getChunk(II)Lnet/minecraft/world/level/chunk/ChunkAccess;")
    private ChunkAccess lads$speed$wgb$chunk(int chunkX, int chunkZ, Operation<ChunkAccess> original) {
        ChunkAccess chunk = this.lads$speed$wgb$at(chunkX, chunkZ, 1);
        return chunk != null ? chunk : original.call(chunkX, chunkZ);
    }

    @WrapMethod(method = "getBlockState")
    private BlockState lads$speed$wgb$block(BlockPos pos, Operation<BlockState> original) {
        ChunkAccess chunk = this.lads$speed$wgb$at(pos);
        return chunk != null ? chunk.getBlockState(pos) : original.call(pos);
    }

    @WrapMethod(method = "getFluidState")
    private FluidState lads$speed$wgb$fluid(BlockPos pos, Operation<FluidState> original) {
        ChunkAccess chunk = this.lads$speed$wgb$at(pos);
        return chunk != null ? chunk.getFluidState(pos) : original.call(pos);
    }
}
