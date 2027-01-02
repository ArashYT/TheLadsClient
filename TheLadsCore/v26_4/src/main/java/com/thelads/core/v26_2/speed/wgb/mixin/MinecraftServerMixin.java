package com.thelads.core.v26_2.speed.wgb.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.wgb.MoreChunks;
import java.util.function.BooleanSupplier;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells {@link MoreChunks} how the server keeps up. */
@SpeedMixin(feature = "worldgen.moreAtOnce", rivals = {"c2me", "noisium", "noisiumed", "moonrise", "vmp", "lithium"})
@Mixin(MinecraftServer.class)
public abstract class MinecraftServerMixin {
    @Shadow public abstract long getAverageTickTimeNanos();

    @Inject(method = "tickServer", at = @At("RETURN"))
    private void lads$speed$wgb$pace(BooleanSupplier haveTime, CallbackInfo ci) {
        MoreChunks.tick(this.getAverageTickTimeNanos());
    }
}
