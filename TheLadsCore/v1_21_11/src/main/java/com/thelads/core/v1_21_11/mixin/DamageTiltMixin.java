package com.thelads.core.v1_21_11.mixin;

import com.thelads.core.client.DamageTilt;
import com.thelads.core.v1_21_11.feature.NativeQualityOfLife;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.client.OptionInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Damage tilt (the Damage Tilt module, common DamageTilt), as 1.8.9's EntityRendererMixin: vanilla's timing and death roll stay. The
 * tilt turns by the hit's direction (Directional; DamageTiltPacketsMixin pairs it with the hurt, so fall damage gets the fixed tilt
 * instead of vanilla's stale hurtDir) or the old fixed way, and Intensity scales it in place of Minecraft's own Damage Tilt slider (hidden by NoVanillaDamageTiltMixin).
 */
@Mixin(GameRenderer.class)
public class DamageTiltMixin {
    @Redirect(method = "bobHurt", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;getHurtDir()F"), require = 1)
    private float lads$direction(LivingEntity entity) {
        if (!NativeQualityOfLife.enabled(DamageTilt.MODULE)) return entity.getHurtDir();
        return DamageTilt.CLIENT.cameraYaw(NativeQualityOfLife.module(DamageTilt.MODULE), System.currentTimeMillis());
    }

    @Redirect(method = "bobHurt", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/OptionInstance;get()Ljava/lang/Object;"), require = 1)
    private Object lads$intensity(OptionInstance<?> option) {
        if (!NativeQualityOfLife.enabled(DamageTilt.MODULE)) return 1.0; // the hidden slider's saved value no longer counts
        return (double) DamageTilt.CLIENT.cameraStrength(NativeQualityOfLife.module(DamageTilt.MODULE), System.currentTimeMillis());
    }
}
