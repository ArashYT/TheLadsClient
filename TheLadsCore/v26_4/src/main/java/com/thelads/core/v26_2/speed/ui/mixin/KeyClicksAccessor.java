package com.thelads.core.v26_2.speed.ui.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@SpeedMixin(feature = "ui.instantKeys")
@Mixin(KeyMapping.class)
public interface KeyClicksAccessor {
    @Accessor("clickCount")
    int lads$speed$ui$clickCount();
}
