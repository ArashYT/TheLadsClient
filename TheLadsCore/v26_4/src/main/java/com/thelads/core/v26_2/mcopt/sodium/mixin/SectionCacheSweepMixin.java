package com.thelads.core.v26_2.mcopt.sodium.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import it.unimi.dsi.fastutil.objects.ReferenceCollection;
import java.util.Iterator;
import java.util.function.Predicate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Sodium tests up to 512 cached sections every frame. Every use moves an entry to the end of the linked map and stamps it with
 * a clock that never runs backwards, so the map is sorted by last use and the sweep can stop at the first live entry.
 */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.world.cloned.ClonedChunkSectionCache", remap = false)
public abstract class SectionCacheSweepMixin {
    @WrapOperation(method = "cleanup", require = 0, at = @At(value = "INVOKE",
            target = "Lit/unimi/dsi/fastutil/objects/ReferenceCollection;removeIf(Ljava/util/function/Predicate;)Z"))
    private boolean lads$removeExpiredFromOldest(ReferenceCollection<Object> sections, Predicate<Object> expired, Operation<Boolean> original) {
        boolean removed = false;
        for (Iterator<Object> it = sections.iterator(); it.hasNext() && expired.test(it.next()); removed = true) {
            it.remove();
        }
        return removed;
    }
}
