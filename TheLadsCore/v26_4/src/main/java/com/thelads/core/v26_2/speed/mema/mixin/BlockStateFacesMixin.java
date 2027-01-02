package com.thelads.core.v26_2.speed.mema.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.mema.SharedShapes;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** One array for block states whose six sides are the same shapes. */
@SpeedMixin(feature = "mem.shapes", rivals = {"ferritecore"})
@Mixin(BlockBehaviour.BlockStateBase.class)
abstract class BlockStateFacesMixin {
    @Shadow private VoxelShape[] occlusionShapesByFace;

    @Inject(method = "initCache()V", at = @At("TAIL"))
    private void lads$speed$mema$faces(CallbackInfo ci) {
        occlusionShapesByFace = SharedShapes.faces(occlusionShapesByFace);
    }
}
