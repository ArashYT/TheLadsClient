package com.thelads.core.v1_21_11.mixin;

import com.thelads.core.client.WorldCheats;
import com.thelads.core.v1_21_11.feature.NativeCheats;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.world.level.GameType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Cheats stay as the host set them (WorldCheats). 1.21.11 has no per-world Guest Command Access: joined players' commands are chosen
 * each time the world is opened, so that choice is kept with the world and ShareToLanCheatsMixin offers it again.
 */
@Mixin(IntegratedServer.class)
public abstract class CheatsMixin {
    @Inject(method = "publishServer(Lnet/minecraft/world/level/GameType;ZI)Z", at = @At("HEAD"), require = 1)
    private void ladsKeepGuests(GameType mode, boolean allowCommands, int port, CallbackInfoReturnable<Boolean> cir) {
        WorldCheats.guests(NativeCheats.folder((IntegratedServer) (Object) this), allowCommands);
    }
}
