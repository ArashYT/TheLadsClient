package com.thelads.core.v26_2.speed.ui.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@SpeedMixin(feature = "ui.prewarm")
@Mixin(CreativeModeTabs.class)
public interface CreativeTabsAccessor {
    @Accessor("CACHED_PARAMETERS")
    static void lads$speed$ui$setCachedParameters(CreativeModeTab.ItemDisplayParameters parameters) {
        throw new AssertionError();
    }
}
