package com.thelads.core.v26_2.speed.ui.mixin;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import net.minecraft.client.gui.screens.TitleScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** The title screen is built as already faded in. */
@SpeedMixin(feature = "ui.snappy")
@Mixin(TitleScreen.class)
public abstract class SnappyTitleMixin {
    @ModifyVariable(method = "<init>(ZLnet/minecraft/client/gui/components/LogoRenderer;)V", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private static boolean lads$speed$ui$noTitleFade(boolean fading) {
        return fading && !SpeedFeature.UI_SNAPPY.on();
    }
}
