package com.thelads.core.v26_2.speed.wga.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The ore vein numbers the game already worked out for the whole chunk. */
@SpeedMixin(feature = "worldgen.surface", rivals = {"c2me", "noisium", "lithium"})
@Mixin(targets = "net.minecraft.world.level.levelgen.material.MaterialRuleContext$PrefillableDensityGetter")
public interface VeinDensityAccess {
    /** Null until the game filled it. */
    @Accessor("prefillBuffer")
    DensityBuffer lads$speed$wga$numbers();

    @Accessor("prefillVolume")
    DensityVolume lads$speed$wga$volume();
}
