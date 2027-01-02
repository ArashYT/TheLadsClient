package com.thelads.core.v26_2.speed.boot.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.boot.G1Room;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** See {@link G1Room}. */
@SpeedMixin(feature = "gc.g1Room")
@Mixin(Minecraft.class)
abstract class MinecraftG1RoomMixin {
    @Inject(method = "onGameLoadFinished", at = @At("HEAD"))
    private void lads$speed$boot$g1Room(CallbackInfo ci) {
        G1Room.apply();
    }
}
