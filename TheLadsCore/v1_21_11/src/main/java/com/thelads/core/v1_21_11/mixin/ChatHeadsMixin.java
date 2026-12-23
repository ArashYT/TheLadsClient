package com.thelads.core.v1_21_11.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.thelads.core.v1_21_11.feature.NativeChatHeads;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.GuiMessage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Chat Heads (NativeChatHeads): each new message's sender, and the graphics its heads are drawn into. */
@Mixin(ChatComponent.class)
public abstract class ChatHeadsMixin {
    @Unique private static final String DRAW = "render(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/gui/Font;IIIZZ)V";

    @Shadow public abstract void rescaleChat();

    @ModifyArg(method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/GuiMessageTag;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/ChatComponent;addMessageToDisplayQueue(Lnet/minecraft/client/GuiMessage;)V"), require = 1)
    private GuiMessage lads$sender(GuiMessage message) {
        return NativeChatHeads.attach(message);
    }

    @Inject(method = DRAW, at = @At("HEAD"), require = 1)
    private void lads$headsDraw(GuiGraphics graphics, Font font, int ticks, int mouseX, int mouseY, boolean focused, boolean cursor, CallbackInfo ci) {
        if (NativeChatHeads.drawing(graphics)) rescaleChat();
    }

    @Inject(method = DRAW, at = @At("RETURN"), require = 1)
    private void lads$headsDrawn(CallbackInfo ci) {
        NativeChatHeads.drawing(null);
    }

    /** 1.21.11: GuiMessage.Line does not keep its message; each new line is given it (ChatLineParentMixin). */
    @ModifyArg(method = "addMessageToDisplayQueue", at = @At(value = "INVOKE", target = "Ljava/util/List;addFirst(Ljava/lang/Object;)V"), require = 1)
    private Object lads$lineParent(Object line, @Local(argsOnly = true) GuiMessage message) {
        ((NativeChatHeads.Parented) line).lads$parent(message);
        return line;
    }
}
