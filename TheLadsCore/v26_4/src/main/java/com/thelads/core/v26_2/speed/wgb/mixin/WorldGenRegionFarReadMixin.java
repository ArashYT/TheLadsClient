package com.thelads.core.v26_2.speed.wgb.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.wgb.FeatureGate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells {@link FeatureGate} how far features look. */
@SpeedMixin(feature = "worldgen.parallelFeatures", rivals = {"c2me", "noisium", "noisiumed", "moonrise", "vmp", "lithium"})
@Mixin(WorldGenRegion.class)
public abstract class WorldGenRegionFarReadMixin {
    @Shadow @Final private ServerLevel level;
    @Shadow @Final private int centerChunkX;
    @Shadow @Final private int centerChunkZ;

    @Inject(method = "warnIfReadOutsideWriteZone",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/util/DevUtil;logAndPauseIfInIde(Ljava/lang/String;)V"))
    private void lads$speed$wgb$lookedFar(int chunkX, int chunkZ, CallbackInfo ci) {
        FeatureGate.lookedFar(this.level, Math.max(Math.abs(chunkX - this.centerChunkX), Math.abs(chunkZ - this.centerChunkZ)));
    }
}
