package com.thelads.core.v1_21_11.mixin;

import com.thelads.core.modules.SurvivalTweaksModule;
import com.thelads.core.v1_21_11.feature.survivaltweaks.NativeSurvivalTweaks;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemEntity.class)
public abstract class SurvivalStableItemEntityMixin {
    /** The random-velocity constructor only chains to the velocity one, so the movement is adjusted once it has been set. */
    @Inject(method = "<init>(Lnet/minecraft/world/level/Level;DDDLnet/minecraft/world/item/ItemStack;)V", at = @At("TAIL"), require = 1)
    private void lads$stabilizeDroppedItemMovement(Level level, double x, double y, double z, ItemStack stack, CallbackInfo ci) {
        ItemEntity instance = (ItemEntity) (Object) this;
        SurvivalTweaksModule mod = SurvivalTweaksModule.get();
        if (NativeSurvivalTweaks.active() && mod != null && mod.isStableBlockDropsEnabled()) {
            Vec3 movement = instance.getDeltaMovement();
            double dy = movement.y;
            Player closestSneaking = level.getNearestPlayer(
                    instance.getX(),
                    instance.getY(),
                    instance.getZ(),
                    2.5D,
                    EntitySelector.NO_SPECTATORS.and(Entity::isSteppingCarefully)
            );
            if (closestSneaking != null) {
                double dist = closestSneaking.distanceTo(instance);
                if (dist > 0.01D) {
                    double rx = closestSneaking.getX() - instance.getX();
                    double ry = closestSneaking.getY() - instance.getY();
                    double rz = closestSneaking.getZ() - instance.getZ();
                    double yVel = dy + Mth.lerp(ry / dist, 0.0D, dist / 2.5D) * 0.25D;
                    instance.setDeltaMovement(rx * 0.1D, yVel, rz * 0.1D);
                    return;
                }
            }
            instance.setDeltaMovement(0.0D, dy, 0.0D);
        }
    }
}
