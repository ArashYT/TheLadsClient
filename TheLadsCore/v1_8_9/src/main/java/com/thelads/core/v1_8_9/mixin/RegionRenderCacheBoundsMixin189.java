package com.thelads.core.v1_8_9.mixin;

import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.RegionRenderCache;
import net.minecraft.util.BlockPos;
import net.minecraft.world.ChunkCache;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The chunk builder's block cache holds 20x20x20 states (the section plus 2 on each side). OptiFine's connected textures ask a pane
 * next to the section for its shape, the pane asks the stairs beside it, and the stairs ask their neighbour: 3 blocks out, past the
 * array ("Tesselating block model", ArrayIndexOutOfBoundsException: Index 8143 out of bounds for length 8000, crash 2026-12-07).
 * A position outside the cache reads ChunkCache's own lookup instead, which covers the neighbour chunks (air past them).
 */
@Mixin(RegionRenderCache.class)
public abstract class RegionRenderCacheBoundsMixin189 extends ChunkCache {
    @Shadow @Final private BlockPos position;

    private RegionRenderCacheBoundsMixin189(World world, BlockPos from, BlockPos to, int sub) {
        super(world, from, to, sub);
    }

    @Inject(method = "getBlockState", at = @At("HEAD"), cancellable = true)
    private void lads$outsideCache(BlockPos pos, CallbackInfoReturnable<IBlockState> cir) {
        int x = pos.getX() - position.getX(), y = pos.getY() - position.getY(), z = pos.getZ() - position.getZ();
        if (x < 0 || x >= 20 || y < 0 || y >= 20 || z < 0 || z >= 20) cir.setReturnValue(super.getBlockState(pos));
    }
}
