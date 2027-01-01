package com.thelads.core.v26_2.speed.boot.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.boot.IdentityAnswers;
import com.thelads.core.v26_2.speed.boot.ShapeOnce;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.SupportType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Method by vancevoj (Antimatter), rebuilt for Lads. See {@link ShapeOnce}; the first repeats are compared with the game's. */
@SpeedMixin(feature = "boot.shapeOnce")
@Mixin(targets = "net.minecraft.world.level.block.state.BlockBehaviour$BlockStateBase$Cache")
abstract class StateCacheShapeOnceMixin {
    @WrapOperation(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/SupportType;isSupporting(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Z"))
    private boolean lads$speed$boot$once(SupportType type, BlockState state, BlockGetter level, BlockPos pos, Direction side, Operation<Boolean> own) {
        IdentityAnswers table = ShapeOnce.active();
        if (table == null) return own.call(type, state, level, pos, side);
        VoxelShape shape = state.getBlockSupportShape(level, pos);
        Boolean kept = table.get(shape, type, side);
        if (kept != null && !ShapeOnce.check()) return kept;
        boolean answer = own.call(type, state, level, pos, side);
        if (kept == null) table.put(shape, type, side, answer);
        else if (kept != answer) SpeedFeature.fail(SpeedFeature.BOOT_SHAPE_ONCE, new IllegalStateException("kept answer differs from the game's"));
        return answer;
    }
}
