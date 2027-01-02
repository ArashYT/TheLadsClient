package com.thelads.core.v26_2.speed.mema.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.mema.SharedStates;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** One flag array for block states that are sturdy on the same sides. Only the constructor writes to it. */
@SpeedMixin(feature = "mem.states", rivals = {"ferritecore"})
@Mixin(targets = "net.minecraft.world.level.block.state.BlockBehaviour$BlockStateBase$Cache")
abstract class StateSturdyFacesMixin {
    @Mutable @Final @Shadow private boolean[] faceSturdy;

    @Inject(method = "<init>(Lnet/minecraft/world/level/block/state/BlockState;)V", at = @At("TAIL"))
    private void lads$speed$mema$sturdy(CallbackInfo ci) {
        faceSturdy = SharedStates.sturdy(faceSturdy);
    }
}
