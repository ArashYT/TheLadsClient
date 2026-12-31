package com.thelads.core.v26_2.qol.mixin;

import com.thelads.core.v26_2.qol.SlowGrant26;
import java.util.function.BooleanSupplier;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftServer.class)
abstract class SlowGrantServerMixin26 {
    @Inject(method = "tickChildren", at = @At("TAIL"), require = 0)
    private void lads$slowGrantTick(BooleanSupplier haveTime, CallbackInfo ci) {
        SlowGrant26.tick((MinecraftServer) (Object) this);
    }
}
