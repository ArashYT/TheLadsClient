package com.thelads.core.v26_2.speed.mema.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.mema.LazyModels;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps the lookup map lazy too (copying it would bake everything), and tells {@link LazyModels} when it is in use. */
@SpeedMixin(feature = "mem.lazyModels", rivals = {"modernfix"})
@Mixin(ModelManager.class)
abstract class LazyLookupMixin {
    @WrapOperation(method = "createBlockStateToModelDispatch(Ljava/util/Map;Lnet/minecraft/client/renderer/block/dispatch/BlockStateModel;)Ljava/util/Map;",
        at = @At(value = "NEW", target = "(Ljava/util/Map;)Ljava/util/IdentityHashMap;"))
    private static IdentityHashMap<BlockState, BlockStateModel> lads$speed$mema$lookup(Map<BlockState, BlockStateModel> baked,
            Operation<IdentityHashMap<BlockState, BlockStateModel>> original) {
        IdentityHashMap<BlockState, BlockStateModel> lazy = LazyModels.lookup(baked);
        return lazy != null ? lazy : original.call(baked);
    }

    @Inject(method = "apply", at = @At("TAIL"))
    private void lads$speed$mema$inUse(CallbackInfo ci) {
        LazyModels.inUse();
    }
}
