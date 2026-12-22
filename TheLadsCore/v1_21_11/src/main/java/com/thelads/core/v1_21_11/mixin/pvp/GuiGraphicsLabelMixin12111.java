package com.thelads.core.v1_21_11.mixin.pvp;

import com.thelads.core.client.PvpVisuals;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Dark Mode: container labels (vanilla's dark gray) turn light while AbstractContainerScreenDarkMixin12111 marks them; every drawString() ends here. */
@Mixin(GuiGraphics.class)
public class GuiGraphicsLabelMixin12111 {
    @ModifyVariable(method = "drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)V", at = @At("HEAD"), argsOnly = true,
        ordinal = 2)
    private int lads$labelColor(int color) {
        return PvpVisuals.label(color);
    }
}
