package com.thelads.core.v26_2.speed.ui.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** No minimum hold on the loading picture. The fades stay: the Lads loading screen draws its own from the same start times. */
@SpeedMixin(feature = "ui.snappy")
@Mixin(LoadingOverlay.class)
public abstract class SnappyOverlayMixin {
    @ModifyReturnValue(method = "isReadyToFadeOut", at = @At("RETURN"))
    private boolean lads$speed$ui$noHold(boolean ready) {
        return ready || SpeedFeature.UI_SNAPPY.on() && lads$speed$ui$noServerWaiting();
    }

    /**
     * The end of the hold is when a reload reports itself done, and for a server's resource pack that report is a packet. So the
     * hold is only dropped in your own world or over the title and options screens, where nobody waits for it.
     */
    @Unique
    private static boolean lads$speed$ui$noServerWaiting() {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc.hasSingleplayerServer()) return true;
            return mc.level == null && (mc.gui.screen() instanceof TitleScreen || mc.gui.screen() instanceof OptionsScreen);
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.UI_SNAPPY, t);
            return false;
        }
    }
}
