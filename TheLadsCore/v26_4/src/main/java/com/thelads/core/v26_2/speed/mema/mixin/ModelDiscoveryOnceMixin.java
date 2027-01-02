package com.thelads.core.v26_2.speed.mema.mixin;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import net.minecraft.client.resources.model.ModelDiscovery;
import net.minecraft.client.resources.model.ResolvableModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Method by vancevoj (Antimatter), rebuilt for Lads. Every block state adds its model, but the states of a fence or a
 * redstone wire share one model object, whose dependencies were then walked once per state with the same outcome.
 */
@SpeedMixin(feature = "boot.resolveOnce", rivals = {"modernfix"})
@Mixin(ModelDiscovery.class)
abstract class ModelDiscoveryOnceMixin {
    @Unique private Set<ResolvableModel> lads$speed$mema$resolved;

    @Inject(method = "addRoot(Lnet/minecraft/client/resources/model/ResolvableModel;)V", at = @At("HEAD"), cancellable = true)
    private void lads$speed$mema$resolveOnce(ResolvableModel root, CallbackInfo ci) {
        if (!SpeedFeature.BOOT_RESOLVE_ONCE.on()) return;
        try {
            if (lads$speed$mema$resolved == null) {
                lads$speed$mema$resolved = Collections.newSetFromMap(new IdentityHashMap<>());
            }
            if (!lads$speed$mema$resolved.add(root)) ci.cancel();
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.BOOT_RESOLVE_ONCE, t);
        }
    }
}
