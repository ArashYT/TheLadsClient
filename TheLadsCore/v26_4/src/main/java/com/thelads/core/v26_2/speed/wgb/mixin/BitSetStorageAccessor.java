package com.thelads.core.v26_2.speed.wgb.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import java.util.BitSet;
import net.minecraft.world.phys.shapes.BitSetDiscreteVoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@SpeedMixin(feature = "worldgen.region", rivals = {"c2me", "noisium", "noisiumed", "moonrise", "vmp", "lithium"})
@Mixin(BitSetDiscreteVoxelShape.class)
public interface BitSetStorageAccessor {
    @Accessor("storage")
    BitSet lads$speed$wgb$storage();
}
