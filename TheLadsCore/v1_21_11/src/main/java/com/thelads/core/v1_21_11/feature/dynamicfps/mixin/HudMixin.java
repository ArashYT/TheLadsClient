// Derived from Dynamic FPS 3.11.9 (MIT); see licenses/DynamicFPS-LICENSE.txt.
package com.thelads.core.v1_21_11.feature.dynamicfps.mixin;

import com.thelads.core.v1_21_11.feature.dynamicfps.util.HudInfoRenderer;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.Gui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
public class HudMixin {
	@Inject(method = "extractCrosshair", at = @At("RETURN"))
	private void extractCrosshair(GuiGraphics graphics, DeltaTracker deltaTracker, CallbackInfo callbackInfo) {
		HudInfoRenderer.renderInfo(graphics);
	}
}
