package com.thelads.core.v26_2.speed.memb.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import net.minecraft.client.gui.font.CodepointMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@SpeedMixin(feature = "mem.glyphs", rivals = {"modernfix", "caxton"})
@Mixin(CodepointMap.class)
public interface CodepointMapAccessor {
    @Accessor("blockMap")
    Object[][] lads$speed$memb$blocks();

    @Accessor("empty")
    Object[] lads$speed$memb$emptyBlock();
}
