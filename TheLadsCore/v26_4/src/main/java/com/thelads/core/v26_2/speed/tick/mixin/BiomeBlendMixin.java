package com.thelads.core.v26_2.speed.tick.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.tick.BiomeBlend;
import it.unimi.dsi.fastutil.objects.Reference2DoubleArrayMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.attribute.EnvironmentAttributeMap;
import net.minecraft.world.attribute.SpatialAttributeInterpolator;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keeps the blend of the biomes around the camera while nothing about it changed. */
@SpeedMixin(feature = "tick.biomes")
@Mixin(SpatialAttributeInterpolator.class)
public abstract class BiomeBlendMixin implements BiomeBlend.Blend {
    @Shadow @Final private Reference2DoubleArrayMap<EnvironmentAttributeMap> weightsBySource;
    @Unique private BiomeBlend lads$speed$tick$blend;

    @Inject(method = "sampleBiomes", at = @At("HEAD"), cancellable = true)
    private void lads$speed$tick$sample(BiomeResolver biomes, Vec3 position, CallbackInfoReturnable<SpatialAttributeInterpolator> cir) {
        if (!(biomes instanceof ClientLevel level)) return;
        if (lads$speed$tick$blend == null) lads$speed$tick$blend = new BiomeBlend();
        if (lads$speed$tick$blend.sample(level, position, weightsBySource)) cir.setReturnValue((SpatialAttributeInterpolator) (Object) this);
    }

    @Inject(method = "clear", at = @At("HEAD"))
    private void lads$speed$tick$cleared(CallbackInfo ci) {
        if (lads$speed$tick$blend != null) lads$speed$tick$blend.forget();
    }

    @Inject(method = "accumulate", at = @At("HEAD"))
    private void lads$speed$tick$added(double weight, EnvironmentAttributeMap attributes, CallbackInfoReturnable<SpatialAttributeInterpolator> cir) {
        if (lads$speed$tick$blend != null) lads$speed$tick$blend.forget();
    }

    @Override
    public Reference2DoubleArrayMap<EnvironmentAttributeMap> lads$speed$tick$weights() { return weightsBySource; }
}
