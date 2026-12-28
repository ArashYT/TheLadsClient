package com.thelads.core.v1_21_1.mixin.menus;

import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Always render LAN server MOTD text with a drop shadow. */
@Mixin(ServerSelectionList.NetworkServerEntry.class)
abstract class LanServerEntryMixin {
    @ModifyArg(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Ljava/lang/String;IIIZ)I", ordinal = 0), index = 5)
    private boolean ladsLanMotdShadow(boolean shadow) {
        return true;
    }
}
