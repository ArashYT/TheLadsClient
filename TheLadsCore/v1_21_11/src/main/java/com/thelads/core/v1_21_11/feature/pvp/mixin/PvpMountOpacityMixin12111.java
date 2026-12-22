package com.thelads.core.v1_21_11.feature.pvp.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.thelads.core.modules.HitColorModule;
import com.thelads.core.v1_21_11.feature.pvp.PvpVisuals12111;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mount Opacity & Damage State: extracts mount status and damage flash overlay V for LivingEntityRenderState.
 */
@Mixin(LivingEntityRenderer.class)
public class PvpMountOpacityMixin12111 {
    private static final String SUBMIT = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;"
        + "Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/CameraRenderState;)V";

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
        at = @At("TAIL"))
    private void lads$markMount(LivingEntity entity, LivingEntityRenderState state, float partial, CallbackInfo ci) {
        ((PvpVisuals12111.MountState) state).lads$mount(PvpVisuals12111.isMount(entity));
        if (com.thelads.core.client.PvpVisuals.HIT_COLOR.on) {
            HitColorModule.DamageType type = HitColorModule.getDamageType(entity.getId());
            if (type == HitColorModule.DamageType.DEFAULT) {
                if (entity.isOnFire()) type = HitColorModule.DamageType.FIRE;
                else if (entity.isUnderWater() && entity.getAirSupply() <= 0) type = HitColorModule.DamageType.DROWNING;
                else if (entity.fallDistance > 2.0F) type = HitColorModule.DamageType.FALL;
            }
            ((PvpVisuals12111.DamageState) state).lads$damageV(type.overlayV);
        }
    }

    @ModifyArg(method = SUBMIT, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;getRenderType("
        + "Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;ZZZ)Lnet/minecraft/client/renderer/rendertype/RenderType;"), index = 2)
    private boolean lads$seeThrough(boolean forceTransparent, @Local(argsOnly = true) LivingEntityRenderState state) {
        return forceTransparent || ((PvpVisuals12111.MountState) state).lads$mount();
    }

    /** The model colour: ARGB.multiply(base colour, model tint); a mount's base is white at the module's opacity. */
    @ModifyArg(method = SUBMIT, at = @At(value = "INVOKE", target = "Lnet/minecraft/util/ARGB;multiply(II)I"), index = 0)
    private int lads$opacity(int baseColor, @Local(argsOnly = true) LivingEntityRenderState state) {
        return ((PvpVisuals12111.MountState) state).lads$mount() ? PvpVisuals12111.mountColor() : baseColor;
    }
}
