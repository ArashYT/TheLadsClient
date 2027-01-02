package com.thelads.core.v26_2.speed.join.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@SpeedMixin(feature = "join.biomeTree")
@Mixin(targets = "net.minecraft.world.level.biome.Climate$RTree$Node")
public interface BiomeNodeBoxAccessor {
    @Accessor("parameterSpace")
    Climate.Parameter[] lads$speed$join$box();
}
