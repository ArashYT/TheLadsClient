package com.thelads.core.v1_21_1.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * HandHolding 1.0 casts every entity posed by {@link PlayerModel} to its player interface at the end of setupAnim, so
 * a piglin or any other humanoid mob crashes the game. The vanilla pose is complete by then: drop the failed cast.
 * Players are left alone.
 */
@Mixin(PlayerModel.class)
public abstract class HandHoldingModelGuardMixin121 {
    @Unique
    private static boolean lads$warned;

    @WrapMethod(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V")
    private void lads$nonPlayerPose(LivingEntity entity, float limbSwing, float limbSwingAmount, float ageInTicks,
            float netHeadYaw, float headPitch, Operation<Void> original) {
        try {
            original.call(entity, limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch);
        } catch (ClassCastException e) {
            if (entity instanceof Player) {
                throw e;
            }
            if (!lads$warned) {
                lads$warned = true;
                LoggerFactory.getLogger("TheLadsCore").warn("[Lads] skipped player-only model code for {}",
                        entity.getType(), e);
            }
        }
    }
}
