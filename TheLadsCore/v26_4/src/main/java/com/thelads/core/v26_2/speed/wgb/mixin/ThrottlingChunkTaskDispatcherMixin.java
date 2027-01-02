package com.thelads.core.v26_2.speed.wgb.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.wgb.MoreChunks;
import net.minecraft.server.level.ThrottlingChunkTaskDispatcher;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** More chunks under way at once. The queue still hands out the nearest first. */
@SpeedMixin(feature = "worldgen.moreAtOnce", rivals = {"c2me", "noisium", "noisiumed", "moonrise", "vmp", "lithium"})
@Mixin(ThrottlingChunkTaskDispatcher.class)
public abstract class ThrottlingChunkTaskDispatcherMixin {
    @ModifyExpressionValue(method = "popTasks",
            at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
                    target = "Lnet/minecraft/server/level/ThrottlingChunkTaskDispatcher;maxChunksInExecution:I"))
    private int lads$speed$wgb$more(int vanilla) {
        return MoreChunks.limit(vanilla);
    }
}
