package com.thelads.core.v1_21_1.mixin.social;

import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import java.util.Map;
import net.fabricmc.fabric.impl.registry.sync.RegistrySyncManager;
import net.fabricmc.fabric.impl.registry.sync.RemappableRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A friend's game leaves ViaFabricPlus's footstep particle out of the ids it sends, so its slot arrives empty. Fabric
 * moves our own copy to the end and crashes on the empty slot when we leave the world. Entries only we have take the
 * empty slots first.
 */
@Mixin(value = RegistrySyncManager.class, remap = false)
public abstract class RegistrySyncHoleMixin {
    @Inject(method = "apply", at = @At("HEAD"), require = 0)
    private static void lads$fillHoles(Map<ResourceLocation, Object2IntMap<ResourceLocation>> map,
            RemappableRegistry.RemapMode mode, CallbackInfo ci) {
        if (mode != RemappableRegistry.RemapMode.REMOTE) return;
        map.forEach((name, ids) -> {
            Registry<?> registry = BuiltInRegistries.REGISTRY.get(name);
            if (registry == null) return;
            IntSet used = new IntOpenHashSet(ids.values());
            int slot = 0;
            for (ResourceLocation own : registry.keySet()) {
                if (ids.containsKey(own)) continue;
                while (used.contains(slot)) slot++;
                ids.put(own, slot++);
            }
        });
    }
}
