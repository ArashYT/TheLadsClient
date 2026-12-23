package com.thelads.core.v1_21_1.mixin.menus;

import net.minecraft.client.gui.screens.DisconnectedScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** AutoReconnect (NativeReconnect121) reads the disconnect reason its filters check. */
@Mixin(DisconnectedScreen.class)
public interface DisconnectedScreenAccess {
    @Accessor("details") net.minecraft.network.DisconnectionDetails lads$details();
}
