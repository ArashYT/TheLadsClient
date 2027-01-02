package com.thelads.core.v26_2.speed.sima.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.sima.SectionColumns;
import com.thelads.core.v26_2.speed.sima.SectionColumnsHolder;
import it.unimi.dsi.fastutil.longs.LongSortedSet;
import net.minecraft.world.level.entity.EntitySectionStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Keeps the sorted section copies of {@link SectionColumns} true to the game's set. {@link EntitySectionStorageWalkMixin} reads them. */
@SpeedMixin(feature = "sim.sectionIndex", rivals = {"lithium", "moonrise"})
@Mixin(EntitySectionStorage.class)
public class EntitySectionStorageIndexMixin implements SectionColumnsHolder {
    @Unique
    private final SectionColumns lads$speed$sima$columns = new SectionColumns(() -> SpeedFeature.fail(
            SpeedFeature.SIM_SECTION_INDEX, new IllegalStateException("section copy differs from the game's set")));

    @Override
    public SectionColumns lads$speed$sima$columns() {
        return this.lads$speed$sima$columns;
    }

    @WrapOperation(method = "createSection", at = @At(value = "INVOKE", remap = false,
            target = "Lit/unimi/dsi/fastutil/longs/LongSortedSet;add(J)Z"))
    private boolean lads$speed$sima$added(LongSortedSet ids, long key, Operation<Boolean> original) {
        boolean added = original.call(ids, key);
        if (added) {
            this.lads$speed$sima$columns.changed(key);
        }
        return added;
    }

    @WrapOperation(method = "remove", at = @At(value = "INVOKE", remap = false,
            target = "Lit/unimi/dsi/fastutil/longs/LongSortedSet;remove(J)Z"))
    private boolean lads$speed$sima$removed(LongSortedSet ids, long key, Operation<Boolean> original) {
        boolean removed = original.call(ids, key);
        if (removed) {
            this.lads$speed$sima$columns.changed(key);
        }
        return removed;
    }
}
