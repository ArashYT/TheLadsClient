package com.thelads.core.v26_2.speed.sima.mixin;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.sima.SectionColumns;
import com.thelads.core.v26_2.speed.sima.SectionColumnsHolder;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongSortedSet;
import java.util.function.LongPredicate;
import net.minecraft.core.SectionPos;
import net.minecraft.util.AbortableIterationConsumer;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntitySection;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * An entity lookup only steps over the sections in its z range. The game steps over every section with a matching x,
 * through the whole loaded world.
 */
@SpeedMixin(feature = "sim.entityQuery", rivals = {"lithium", "moonrise"})
@Mixin(EntitySectionStorage.class)
public class EntitySectionStorageWalkMixin<T extends EntityAccess> {
    @Shadow
    @Final
    private Long2ObjectMap<EntitySection<T>> sections;

    @Shadow
    @Final
    private LongSortedSet sectionIds;

    @Inject(method = "forEachAccessibleNonEmptySection", at = @At("HEAD"), cancellable = true)
    private void lads$speed$sima$walkRange(AABB bb, AbortableIterationConsumer<EntitySection<T>> output, CallbackInfo ci) {
        if (!SpeedFeature.SIM_ENTITY_QUERY.on()) {
            return;
        }
        // The same margins as the game's own walk.
        int xMin = SectionPos.posToSectionCoord(bb.minX - 2.0);
        int xMax = SectionPos.posToSectionCoord(bb.maxX + 2.0);
        int zMin = SectionPos.posToSectionCoord(bb.minZ - 2.0);
        int zMax = SectionPos.posToSectionCoord(bb.maxZ + 2.0);
        if (!SectionColumns.fits(xMin, xMax, zMin, zMax)) {
            return;
        }
        int yMin = SectionPos.posToSectionCoord(bb.minY - 4.0);
        int yMax = SectionPos.posToSectionCoord(bb.maxY + 0.0);
        SectionColumns columns = SpeedFeature.SIM_SECTION_INDEX.on() && this instanceof SectionColumnsHolder holder
                ? holder.lads$speed$sima$columns() : null;
        LongPredicate stop = key -> {
            EntitySection<T> section = this.sections.get(key);
            return section != null && !section.isEmpty() && section.getStatus().isAccessible()
                    && output.accept(section).shouldAbort();
        };
        // No way back to the game's walk once a section was handed out, so nothing is caught here.
        ci.cancel();
        for (int x = xMin; x <= xMax; x++) {
            boolean stopped = columns != null && columns.usable()
                    ? columns.walk(this.sectionIds, x, yMin, yMax, zMin, zMax, stop)
                    : SectionColumns.walkSet(this.sectionIds, x, yMin, yMax, zMin, zMax, stop);
            if (stopped) {
                return;
            }
        }
    }
}
