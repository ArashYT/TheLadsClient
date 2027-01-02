package com.thelads.core.v26_2.speed.simb.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.simb.TickEpoch;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Every block entity asks its chunk whether it runs. All but the world border is the same for the whole chunk, so it is
 * worked out once per chunk and round.
 */
@SpeedMixin(feature = "sim.beDispatch", rivals = {"lithium", "c2me", "moonrise", "servercore", "vmp"})
@Mixin(LevelChunk.class)
public abstract class ChunkRunsMixin {
    @Shadow @Final private Level level;

    @Unique private int lads$speed$simb$epoch;
    @Unique private boolean lads$speed$simb$runs;

    @WrapMethod(method = "isTicking(Lnet/minecraft/core/BlockPos;)Z")
    private boolean lads$speed$simb$oncePerChunk(BlockPos pos, Operation<Boolean> original) {
        if (!SpeedFeature.SIM_BE_DISPATCH.on() || !(level instanceof ServerLevel)) return original.call(pos);
        ChunkPos own = ((LevelChunk) (Object) this).getPos();
        if (pos.getX() >> 4 != own.x() || pos.getZ() >> 4 != own.z()) return original.call(pos);
        if (!level.getWorldBorder().isWithinBounds(pos)) return false;
        int epoch = TickEpoch.now();
        if (lads$speed$simb$epoch != epoch) {
            boolean runs = original.call(pos);
            lads$speed$simb$runs = runs;
            lads$speed$simb$epoch = epoch;
            return runs;
        }
        boolean runs = lads$speed$simb$runs;
        if (TickEpoch.CHUNK_CHECK.next()) {
            boolean vanilla = original.call(pos);
            if (vanilla != runs) SpeedFeature.fail(SpeedFeature.SIM_BE_DISPATCH, new IllegalStateException("chunk run state was stale"));
            return vanilla;
        }
        return runs;
    }

    @Inject(method = "setFullStatus", at = @At("RETURN"))
    private void lads$speed$simb$statusSource(CallbackInfo ci) {
        TickEpoch.bump();
    }
}
