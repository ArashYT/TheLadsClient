package com.thelads.core.v26_2.speed.light.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.light.LightLayers;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.level.chunk.DataLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Publishing copied the table of every lit section for each light change, however small. */
@SpeedMixin(feature = "light.snapshots", rivals = {"scalablelux", "starlight", "moonrise", "phosphor"})
@Mixin(targets = {
        "net.minecraft.world.level.lighting.BlockLightSectionStorage$BlockDataLayerStorageMap",
        "net.minecraft.world.level.lighting.SkyLightSectionStorage$SkyDataLayerStorageMap"})
public abstract class LightMapCopyMixin {
    @WrapOperation(method = {
            "copy()Lnet/minecraft/world/level/lighting/BlockLightSectionStorage$BlockDataLayerStorageMap;",
            "copy()Lnet/minecraft/world/level/lighting/SkyLightSectionStorage$SkyDataLayerStorageMap;"},
            at = @At(value = "INVOKE",
                    target = "Lit/unimi/dsi/fastutil/longs/Long2ObjectOpenHashMap;clone()Lit/unimi/dsi/fastutil/longs/Long2ObjectOpenHashMap;"))
    private Long2ObjectOpenHashMap<DataLayer> lads$speed$light$clone(Long2ObjectOpenHashMap<DataLayer> map,
            Operation<Long2ObjectOpenHashMap<DataLayer>> original) {
        Long2ObjectOpenHashMap<DataLayer> shared = (Object) this instanceof LightLayers own ? own.lads$speed$light$publish(map) : null;
        return shared != null ? shared : original.call(map);
    }

    @Inject(method = {
            "copy()Lnet/minecraft/world/level/lighting/BlockLightSectionStorage$BlockDataLayerStorageMap;",
            "copy()Lnet/minecraft/world/level/lighting/SkyLightSectionStorage$SkyDataLayerStorageMap;"},
            at = @At("RETURN"))
    private void lads$speed$light$handOver(CallbackInfoReturnable<Object> cir) {
        if ((Object) this instanceof LightLayers own) own.lads$speed$light$handTo(cir.getReturnValue());
    }
}
