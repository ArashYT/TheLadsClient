package com.thelads.core.v1_20_1.hudextras.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(targets = "net.minecraft.client.tutorial.Tutorial$TimedToast")
public interface TimedToastAccessor1201 {
    /** One tick older; true = its time is up and it was told to hide. */
    @Invoker("updateProgress") boolean lads$updateProgress();
}
