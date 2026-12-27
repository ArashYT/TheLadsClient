package com.thelads.core.v1_21_11.qol.mixin;

import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import net.fabricmc.fabric.impl.client.registry.sync.ClientRegistrySyncHandler;
import net.fabricmc.fabric.impl.registry.sync.packet.RegistrySyncPayload;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A friend's game leaves ViaFabricPlus's footstep particle out of the ids it sends, so its slot arrives empty. Fabric
 * moves our own copy to the end and crashes on the empty slot when we leave the world. Entries only we have take the
 * empty slots first.
 */
@Mixin(value = ClientRegistrySyncHandler.class, remap = false)
public abstract class RegistrySyncHoleMixin12111 {
    @Inject(method = "apply", at = @At("HEAD"), require = 0)
    private static void lads$fillHoles(RegistrySyncPayload payload, CallbackInfo ci) {
        payload.registryMap().forEach((name, ids) -> {
            Registry<?> registry = BuiltInRegistries.REGISTRY.getValue(name);
            if (registry == null) return;
            IntSet used = new IntOpenHashSet(ids.values());
            int slot = 0;
            for (Identifier own : registry.keySet()) {
                if (ids.containsKey(own)) continue;
                while (used.contains(slot)) slot++;
                ids.put(own, slot++);
            }
        });
    }
}
