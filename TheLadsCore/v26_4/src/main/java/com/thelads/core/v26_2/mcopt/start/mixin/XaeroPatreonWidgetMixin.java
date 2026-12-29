package com.thelads.core.v26_2.mcopt.start.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

/** Widgets parsed by the background check touch the widget list and the GPU, so they are built on the main thread. */
@Pseudo
@Mixin(targets = "xaero.lib.patreon.Patreon", remap = false)
public class XaeroPatreonWidgetMixin {
    @WrapOperation(method = "checkPatreon", require = 0, at = @At(value = "INVOKE",
            target = "Lxaero/lib/client/gui/widget/online/WidgetLoadingHandler;loadWidget(Ljava/lang/String;)V"))
    private static void lads$loadWidgetOnMainThread(@Coerce Object loader, String line, Operation<Void> original) {
        if ("Lads-XaeroPatreon".equals(Thread.currentThread().getName())) {
            Minecraft.getInstance().execute(() -> original.call(loader, line));
        } else {
            original.call(loader, line);
        }
    }
}
