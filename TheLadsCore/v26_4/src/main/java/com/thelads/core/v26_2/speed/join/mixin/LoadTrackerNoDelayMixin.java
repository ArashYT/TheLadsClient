package com.thelads.core.v26_2.speed.join.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Drops the fixed extra wait of a newly made world. It also decides when "player loaded" is sent, so the gate is asked each time. */
@SpeedMixin(feature = "join.fastExit")
@Mixin(LevelLoadTracker.class)
abstract class LoadTrackerNoDelayMixin {
    @ModifyExpressionValue(method = "isLevelReady", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
            target = "Lnet/minecraft/client/multiplayer/LevelLoadTracker;closeDelayMs:J"))
    private long lads$speed$join$closeDelay(long vanilla) {
        return SpeedFeature.JOIN_FAST_EXIT.on() ? 0L : vanilla;
    }
}
