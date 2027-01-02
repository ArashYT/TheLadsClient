package com.thelads.core.v26_2.speed.text.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.text.KeptOrder;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;

/** See {@link KeptOrder}. */
@SpeedMixin(feature = "text.layout", rivals = {"caxton", "modernui"})
@Mixin(ClientLanguage.class)
public abstract class LanguageOrderMixin {
    @WrapMethod(method = "getVisualOrder(Lnet/minecraft/network/chat/FormattedText;)Lnet/minecraft/util/FormattedCharSequence;")
    private FormattedCharSequence lads$speed$text$keptOrder(FormattedText text, Operation<FormattedCharSequence> original) {
        return KeptOrder.of(this, text, same -> original.call(same));
    }
}
