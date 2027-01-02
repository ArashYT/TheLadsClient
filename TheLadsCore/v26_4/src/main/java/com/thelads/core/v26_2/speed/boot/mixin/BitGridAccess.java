package com.thelads.core.v26_2.speed.boot.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import java.util.BitSet;
import net.minecraft.world.phys.shapes.BitSetDiscreteVoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@SpeedMixin(feature = "boot.gridUnion")
@Mixin(BitSetDiscreteVoxelShape.class)
public interface BitGridAccess {
    @Accessor("storage") BitSet lads$speed$boot$storage();
    @Accessor("xMin") void lads$speed$boot$xMin(int value);
    @Accessor("yMin") void lads$speed$boot$yMin(int value);
    @Accessor("zMin") void lads$speed$boot$zMin(int value);
    @Accessor("xMax") void lads$speed$boot$xMax(int value);
    @Accessor("yMax") void lads$speed$boot$yMax(int value);
    @Accessor("zMax") void lads$speed$boot$zMax(int value);
}
