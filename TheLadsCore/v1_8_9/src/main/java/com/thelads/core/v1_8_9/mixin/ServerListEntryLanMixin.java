package com.thelads.core.v1_8_9.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.ServerListEntryLanDetected;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Always render LAN server MOTD text with a drop shadow. */
@Mixin(ServerListEntryLanDetected.class)
public abstract class ServerListEntryLanMixin {
    @WrapOperation(method = "drawEntry", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/FontRenderer;drawString(Ljava/lang/String;III)I", ordinal = 1))
    private int ladsLanMotdShadow(FontRenderer font, String text, int x, int y, int color, Operation<Integer> original) {
        return font.drawStringWithShadow(text, x, y, color);
    }
}
