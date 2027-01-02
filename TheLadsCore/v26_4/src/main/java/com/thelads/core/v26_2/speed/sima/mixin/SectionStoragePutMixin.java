package com.thelads.core.v26_2.speed.sima.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.sima.PoiColumnsHolder;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.world.level.chunk.storage.SectionStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Reports every section put into the storage, whether the feature is on or not, so the columns are always right. */
@SpeedMixin(feature = "sim.poi", rivals = {"lithium", "moonrise", "c2me"})
@Mixin(SectionStorage.class)
public class SectionStoragePutMixin {
    @WrapOperation(
            method = {"getOrCreate(J)Ljava/lang/Object;",
                    "unpackChunk(Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/world/level/chunk/storage/SectionStorage$PackedChunk;)V"},
            at = @At(value = "INVOKE", remap = false,
                    target = "Lit/unimi/dsi/fastutil/longs/Long2ObjectMap;put(JLjava/lang/Object;)Ljava/lang/Object;"))
    private Object lads$speed$sima$reportPut(Long2ObjectMap<?> storage, long section, Object value,
            Operation<Object> original) {
        Object before = original.call(storage, section, value);
        if (this instanceof PoiColumnsHolder holder) {
            holder.lads$speed$sima$sectionPut(section);
        }
        return before;
    }
}
