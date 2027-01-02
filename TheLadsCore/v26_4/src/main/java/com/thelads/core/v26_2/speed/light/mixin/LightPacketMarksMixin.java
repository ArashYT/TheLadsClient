package com.thelads.core.v26_2.speed.light.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A light packet marks 3x3x3 sections for each of its sections, going up: after the first, mark only what is new. */
@SpeedMixin(feature = "light.packetMarks", rivals = {"scalablelux", "starlight", "moonrise", "phosphor"})
@Mixin(ClientPacketListener.class)
public abstract class LightPacketMarksMixin {
    @WrapOperation(method = "readSectionList", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;setSectionDirtyWithNeighbors(III)V"))
    private void lads$speed$light$mark(ClientLevel level, int x, int y, int z, Operation<Void> original,
            @Share("marked") LocalBooleanRef marked, @Share("last") LocalIntRef last) {
        int above = y - last.get();
        if (marked.get() && (above == 1 || above == 2) && SpeedFeature.LIGHT_PACKET_MARKS.on()) {
            level.setSectionRangeDirty(x - 1, last.get() + 2, z - 1, x + 1, y + 1, z + 1);
        } else {
            original.call(level, x, y, z);
        }
        marked.set(true);
        last.set(y);
    }
}
