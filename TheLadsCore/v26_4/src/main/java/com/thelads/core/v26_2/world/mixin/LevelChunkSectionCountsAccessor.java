package com.thelads.core.v26_2.world.mixin;

import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes {@link LevelChunkSection} block/fluid counter shorts for canonical SHA-256
 * worldgen bit-exactness verification ({@code WorldGenHashTest26}).
 */
@Mixin(LevelChunkSection.class)
public interface LevelChunkSectionCountsAccessor {
    @Accessor("nonEmptyBlockCount")
    short lads$getNonEmptyBlockCount();

    @Accessor("tickingBlockCount")
    short lads$getTickingBlockCount();

    @Accessor("tickingFluidCount")
    short lads$getTickingFluidCount();
}
