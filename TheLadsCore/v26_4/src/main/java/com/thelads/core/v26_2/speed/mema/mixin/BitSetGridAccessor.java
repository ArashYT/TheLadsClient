package com.thelads.core.v26_2.speed.mema.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import java.util.BitSet;
import net.minecraft.world.phys.shapes.BitSetDiscreteVoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@SpeedMixin(feature = "mem.shapes", rivals = {"ferritecore"})
@Mixin(BitSetDiscreteVoxelShape.class)
public interface BitSetGridAccessor {
    @Accessor("storage") BitSet lads$speed$mema$storage();
    @Accessor("xMin") int lads$speed$mema$xMin();
    @Accessor("yMin") int lads$speed$mema$yMin();
    @Accessor("zMin") int lads$speed$mema$zMin();
    @Accessor("xMax") int lads$speed$mema$xMax();
    @Accessor("yMax") int lads$speed$mema$yMax();
    @Accessor("zMax") int lads$speed$mema$zMax();
}
