package com.thelads.core.v26_2.speed.mema.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.mema.LazyModels;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.BiFunction;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Leaves the block state models (the first of the two bakes) to {@link LazyModels}; item models are baked as always. */
@SpeedMixin(feature = "mem.lazyModels", rivals = {"modernfix"})
@Mixin(ModelBakery.class)
abstract class LazyBakeMixin {
    @WrapOperation(method = "bakeModels(Lnet/minecraft/client/resources/model/sprite/MaterialBaker;Ljava/util/concurrent/Executor;)Ljava/util/concurrent/CompletableFuture;",
        at = @At(value = "INVOKE", ordinal = 0, target = "Lnet/minecraft/util/thread/ParallelMapTransform;schedule(Ljava/util/Map;Ljava/util/function/BiFunction;Ljava/util/concurrent/Executor;)Ljava/util/concurrent/CompletableFuture;"))
    private CompletableFuture<Map<BlockState, BlockStateModel>> lads$speed$mema$bakeLater(Map<BlockState, BlockStateModel.UnbakedRoot> unbaked,
            BiFunction<BlockState, BlockStateModel.UnbakedRoot, BlockStateModel> bake, Executor executor,
            Operation<CompletableFuture<Map<BlockState, BlockStateModel>>> original) {
        Map<BlockState, BlockStateModel> lazy = LazyModels.open(unbaked, bake);
        return lazy != null ? CompletableFuture.completedFuture(lazy) : original.call(unbaked, bake, executor);
    }
}
