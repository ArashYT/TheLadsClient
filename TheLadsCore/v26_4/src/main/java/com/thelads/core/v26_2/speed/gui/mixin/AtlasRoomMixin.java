package com.thelads.core.v26_2.speed.gui.mixin;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.gui.render.DynamicAtlasAllocator;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Each frame the game counts the items on the sheet and in the frame together, each once, by looking every one up. If even
 * counting the shared ones twice fits, the answer is yes without a lookup. Only a nearly full sheet is counted the long way.
 */
@SpeedMixin(feature = "gui.atlas", rivals = {"immediatelyfast", "exordium"})
@Mixin(DynamicAtlasAllocator.class)
abstract class AtlasRoomMixin {
    @Shadow @Final private List<?> slots;
    @Shadow @Final private Map<?, ?> usedSlotByKey;

    @Inject(method = "hasSpaceForAll(Ljava/util/Set;)Z", at = @At("HEAD"), cancellable = true)
    private void lads$speed$gui$roomForAll(Set<?> keys, CallbackInfoReturnable<Boolean> cir) {
        if (SpeedFeature.GUI_ATLAS.on() && this.usedSlotByKey.size() + keys.size() <= this.slots.size()) cir.setReturnValue(true);
    }
}
