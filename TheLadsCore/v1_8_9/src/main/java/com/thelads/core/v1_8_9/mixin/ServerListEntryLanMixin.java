package com.thelads.core.v1_8_9.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.ServerListEntryLanDetected;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Always render LAN server MOTD text with a drop shadow. */
@Mixin(ServerListEntryLanDetected.class)
public abstract class ServerListEntryLanMixin {
    @Unique
    private static String lads$resetStyleTail(String text) {
        if (text == null || text.isEmpty()) return text;
        int trailing = 0;
        for (int i = text.length() - 1; i >= 0 && text.charAt(i) == '\u00a7'; i--) trailing++;
        return (trailing & 1) == 1 ? text + "r" : text + "\u00a7r";
    }

    @WrapOperation(method = "drawEntry", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/FontRenderer;drawString(Ljava/lang/String;III)I", ordinal = 1))
    private int ladsLanMotdShadow(FontRenderer font, String text, int x, int y, int color, Operation<Integer> original) {
        return font.drawStringWithShadow(lads$resetStyleTail(text), x, y, color);
    }
}
