package com.thelads.core.v26_2.speed.memb.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import net.minecraft.client.gui.font.providers.UnihexProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@SpeedMixin(feature = "mem.glyphs", rivals = {"modernfix", "caxton"})
@Mixin(targets = "net.minecraft.client.gui.font.providers.UnihexProvider$Glyph")
public interface UnihexGlyphAccessor {
    @Accessor("contents")
    UnihexProvider.LineData lads$speed$memb$contents();

    @Accessor("left")
    int lads$speed$memb$left();

    @Accessor("right")
    int lads$speed$memb$right();
}
