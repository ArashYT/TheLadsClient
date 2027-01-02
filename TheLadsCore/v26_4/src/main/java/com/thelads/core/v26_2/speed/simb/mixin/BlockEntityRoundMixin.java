package com.thelads.core.v26_2.speed.simb.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.simb.TickEpoch;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Block entities of one chunk mostly follow each other in the list, so the last chunk's answer is kept. */
@SpeedMixin(feature = "sim.beDispatch", rivals = {"lithium", "c2me", "moonrise", "servercore", "vmp"})
@Mixin(Level.class)
public abstract class BlockEntityRoundMixin {
    @Unique private long lads$speed$simb$chunk;
    @Unique private int lads$speed$simb$epoch;
    @Unique private boolean lads$speed$simb$runs;

    @Inject(method = "tickBlockEntities()V", at = @At("HEAD"))
    private void lads$speed$simb$newRound(CallbackInfo ci) {
        if ((Object) this instanceof ServerLevel) TickEpoch.bump();
    }

    @WrapOperation(method = "tickBlockEntities()V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;shouldTickBlocksAt(Lnet/minecraft/core/BlockPos;)Z"))
    private boolean lads$speed$simb$lastChunk(Level level, BlockPos pos, Operation<Boolean> original) {
        if (!SpeedFeature.SIM_BE_DISPATCH.on() || !(level instanceof ServerLevel)) return original.call(level, pos);
        long chunk = ChunkPos.pack(pos);
        int epoch = TickEpoch.now();
        if (lads$speed$simb$epoch != epoch || lads$speed$simb$chunk != chunk) {
            boolean runs = original.call(level, pos);
            lads$speed$simb$runs = runs;
            lads$speed$simb$chunk = chunk;
            lads$speed$simb$epoch = epoch;
            return runs;
        }
        boolean runs = lads$speed$simb$runs;
        if (TickEpoch.LEVEL_CHECK.next()) {
            boolean vanilla = original.call(level, pos);
            if (vanilla != runs) SpeedFeature.fail(SpeedFeature.SIM_BE_DISPATCH, new IllegalStateException("simulation level was stale"));
            return vanilla;
        }
        return runs;
    }
}
