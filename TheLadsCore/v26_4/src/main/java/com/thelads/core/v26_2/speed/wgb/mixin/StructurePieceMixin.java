package com.thelads.core.v26_2.speed.wgb.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thelads.core.v26_2.speed.SpeedMixin;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import org.spongepowered.asm.mixin.Mixin;

/** Strongholds and jungle temples share one block chooser each, which keeps its choice between two calls: one user at a time. */
@SpeedMixin(feature = "worldgen.parallelFeatures", rivals = {"c2me", "noisium", "noisiumed", "moonrise", "vmp", "lithium"})
@Mixin(StructurePiece.class)
public abstract class StructurePieceMixin {
    @WrapMethod(method = "generateBox(Lnet/minecraft/world/level/WorldGenLevel;Lnet/minecraft/world/level/levelgen/structure/BoundingBox;IIIIIIZLnet/minecraft/util/RandomSource;Lnet/minecraft/world/level/levelgen/structure/StructurePiece$BlockSelector;)V")
    private void lads$speed$wgb$oneChooser(
            WorldGenLevel level, BoundingBox chunkBox, int x0, int y0, int z0, int x1, int y1, int z1, boolean skipAir,
            RandomSource random, StructurePiece.BlockSelector selector, Operation<Void> original) {
        synchronized (selector) {
            original.call(level, chunkBox, x0, y0, z0, x1, y1, z1, skipAir, random, selector);
        }
    }
}
