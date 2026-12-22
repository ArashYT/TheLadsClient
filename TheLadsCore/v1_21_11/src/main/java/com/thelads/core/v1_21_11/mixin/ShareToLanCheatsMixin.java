package com.thelads.core.v1_21_11.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.thelads.core.client.WorldCheats;
import com.thelads.core.v1_21_11.feature.NativeCheats;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ShareToLanScreen;
import net.minecraft.client.server.IntegratedServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Open to LAN starts with the host's last Allow Commands choice for this world (CheatsMixin keeps it). */
@Mixin(ShareToLanScreen.class)
public abstract class ShareToLanCheatsMixin {
    @ModifyExpressionValue(method = "init", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/storage/WorldData;isAllowCommands()Z"), require = 1)
    private boolean ladsRememberedGuests(boolean allowed) {
        IntegratedServer server = Minecraft.getInstance().getSingleplayerServer();
        Boolean kept = server == null ? null : WorldCheats.guests(NativeCheats.folder(server));
        return kept == null ? allowed : kept;
    }
}
