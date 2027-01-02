package com.thelads.core.v26_2.speed.wgb.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thelads.core.v26_2.speed.SpeedMixin;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.stateproviders.RandomizedIntStateProvider;
import org.spongepowered.asm.mixin.Mixin;

/** It remembers the property it found last and reads it again further down: one user at a time. */
@SpeedMixin(feature = "worldgen.parallelFeatures", rivals = {"c2me", "noisium", "noisiumed", "moonrise", "vmp", "lithium"})
@Mixin(RandomizedIntStateProvider.class)
public abstract class RandomizedIntStateProviderMixin {
    @WrapMethod(method = "getState")
    private BlockState lads$speed$wgb$oneUser(LevelAccessor level, RandomSource random, BlockPos pos, Operation<BlockState> original) {
        synchronized (this) {
            return original.call(level, random, pos);
        }
    }
}
