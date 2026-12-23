package com.thelads.core.v1_21_11.mixin;

import com.thelads.core.client.ChatTweaks;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.components.ChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Chat Peek (ChatTweaks12111): while its key is held the HUD draws the chat as the chat screen does (every line, no fade). */
@Mixin(Gui.class)
public abstract class ChatTweaksHudMixin12111 {
    @ModifyArg(method = "renderChat", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/ChatComponent;render(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/gui/Font;IIIZZ)V"), index = 5, require = 1)
    private boolean lads$peek(boolean focused) {
        return ChatTweaks.peeking || focused;
    }
}
