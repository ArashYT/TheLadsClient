package com.thelads.core.v26_2.speed.sima.mixin;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.feature.async.AsyncTicking;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.sima.PoiColumns;
import com.thelads.core.v26_2.speed.sima.PoiColumnsHolder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.ai.village.poi.PoiSection;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Searches for beds, job sites, bells and portals go chunk by chunk, and in each chunk only through the sections that
 * have something. Chunks, sections and records come in the game's order, and a chunk is still loaded only when the
 * search reaches it.
 */
@SpeedMixin(feature = "sim.poi", rivals = {"lithium", "moonrise", "c2me"})
@Mixin(PoiManager.class)
public class PoiManagerColumnsMixin implements PoiColumnsHolder {
    @Unique
    private static final PoiSection[] lads$speed$sima$NONE = new PoiSection[0];

    @Unique
    private final PoiColumns<PoiSection> lads$speed$sima$columns = new PoiColumns<>();

    @Override
    public void lads$speed$sima$sectionPut(long section) {
        PoiColumns<PoiSection> columns = this.lads$speed$sima$columns;
        // Null only if the parent constructor ever puts a section.
        if (columns != null) {
            columns.changed(ChunkPos.pack(SectionPos.x(section), SectionPos.z(section)));
        }
    }

    @Inject(method = "getInChunk", at = @At("HEAD"), cancellable = true)
    private void lads$speed$sima$knownSections(Predicate<Holder<PoiType>> types, ChunkPos chunk,
            PoiManager.Occupancy occupancy, CallbackInfoReturnable<Stream<PoiRecord>> cir) {
        PoiColumns<PoiSection> columns = this.lads$speed$sima$columns;
        if (!SpeedFeature.SIM_POI.on() || !columns.usable() || AsyncTicking.onWorker()) {
            return;
        }
        PoiSection[] sections;
        try {
            sections = columns.get(chunk.pack(), key -> this.lads$speed$sima$read(chunk));
        } catch (RuntimeException e) {
            SpeedFeature.fail(SpeedFeature.SIM_POI, e);
            return;
        }
        cir.setReturnValue(sections.length == 0 ? Stream.empty()
                : Arrays.stream(sections).flatMap(section -> section.getRecords(types, occupancy)));
    }

    @Unique
    @SuppressWarnings("unchecked")
    private PoiSection[] lads$speed$sima$read(ChunkPos chunk) {
        SectionStorageInvoker<PoiSection> storage = (SectionStorageInvoker<PoiSection>) (Object) this;
        int top = storage.lads$speed$sima$height().getMaxSectionY();
        List<PoiSection> present = null;
        for (int y = storage.lads$speed$sima$height().getMinSectionY(); y <= top; y++) {
            PoiSection section = storage.lads$speed$sima$getOrLoad(SectionPos.asLong(chunk.x(), y, chunk.z())).orElse(null);
            if (section != null) {
                if (present == null) {
                    present = new ArrayList<>();
                }
                present.add(section);
            }
        }
        return present == null ? lads$speed$sima$NONE : present.toArray(lads$speed$sima$NONE);
    }
}
