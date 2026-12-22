package com.thelads.core.v1_21_1.mixin.menus;

import com.thelads.core.client.pack.PackMenuSettings;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;
import net.minecraft.client.gui.screens.packs.TransferableSelectionList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * No background or separator bars behind the server entries on the multiplayer screen, and behind the pack lists while the
 * pack menu is transparent. 1.21.1 declares both draws in AbstractSelectionList only.
 */
@Mixin(AbstractSelectionList.class)
public abstract class ServerListBackgroundMixin {
    @Inject(method = {"renderListBackground", "renderListSeparators"}, at = @At("HEAD"), cancellable = true, require = 2)
    private void ladsNoListBackground(GuiGraphics graphics, CallbackInfo ci) {
        Object list = this;
        if (list instanceof ServerSelectionList || list instanceof TransferableSelectionList && PackMenuSettings.isTransparent()) ci.cancel();
    }
}
