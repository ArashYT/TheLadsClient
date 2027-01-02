package com.thelads.core.v26_2.speed.text.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.text.KeptLayouts;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.state.gui.GuiTextRenderState;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** See {@link KeptLayouts}. */
@SpeedMixin(feature = "text.layout", rivals = {"caxton", "modernui"})
@Mixin(GuiTextRenderState.class)
public abstract class GuiTextLayoutMixin {
    @WrapOperation(method = "ensurePrepared()Lnet/minecraft/client/gui/Font$PreparedText;", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/Font;prepareText(Lnet/minecraft/util/FormattedCharSequence;FFIZZI)Lnet/minecraft/client/gui/Font$PreparedText;"))
    private Font.PreparedText lads$speed$text$keptLayout(Font font, FormattedCharSequence text, float x, float y, int color,
            boolean shadow, boolean includeEmpty, int background, Operation<Font.PreparedText> original) {
        return KeptLayouts.text(font, text, x, y, color, shadow, includeEmpty, background,
                same -> original.call(font, same, x, y, color, shadow, includeEmpty, background));
    }
}
