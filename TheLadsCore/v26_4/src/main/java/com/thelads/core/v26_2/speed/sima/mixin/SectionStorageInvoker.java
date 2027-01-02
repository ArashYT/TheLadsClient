package com.thelads.core.v26_2.speed.sima.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import java.util.Optional;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.storage.SectionStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** What {@link PoiManagerColumnsMixin} needs from its parent class. */
@SpeedMixin(feature = "sim.poi", rivals = {"lithium", "moonrise", "c2me"})
@Mixin(SectionStorage.class)
public interface SectionStorageInvoker<R> {
    @Invoker("getOrLoad")
    Optional<R> lads$speed$sima$getOrLoad(long section);

    @Accessor("levelHeightAccessor")
    LevelHeightAccessor lads$speed$sima$height();
}
