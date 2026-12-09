// Derived from Optimized Cushions 1.0.0 (tag 1.0.0) by NikitaCartes (MIT); see META-INF/lads-sources/cushions/LICENSE.
package com.thelads.core.v26_2.embedded.cushions.mixin.server;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.Cushion;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import com.thelads.core.v26_2.embedded.cushions.server.TrackedEntityExt;

@Mixin(targets = "net.minecraft.server.level.ChunkMap$TrackedEntity")
public abstract class TrackedEntityMixin implements TrackedEntityExt {
    @Shadow
    @Final
    private ServerEntity serverEntity;

    @Shadow
    @Final
    private Entity entity;

    @Override
    public Entity optimizedcushions$entity() {
        return this.entity;
    }

    @Override
    public ServerEntity optimizedcushions$serverEntity() {
        return this.serverEntity;
    }

    // 26.4 moved the inEntityTickingRange/sendChanges gate from ChunkMap.tick() into TrackedEntity.sendChanges().
    // sectionPosChanged || entity.needsSync still short-circuits ahead of this check, so non-quiescent updates always send.
    @WrapOperation(
            method = "sendChanges()V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/level/ChunkMap$DistanceManager;inEntityTickingRange(J)Z"
            )
    )
    private boolean optimizedcushions$skipQuiescentSendChanges(
            final @Coerce Object distanceManager, final long chunkKey, final Operation<Boolean> original
    ) {
        try {
            if (this.entity instanceof Cushion
                    && !this.entity.syncVelocity
                    && !this.entity.syncPosition
                    && !this.entity.getEntityData().isDirty()
                    && this.entity.getPassengers().isEmpty()
                    && ((ServerEntityAccessor) this.serverEntity)
                            .optimizedcushions$getLastPassengers().isEmpty()) {
                return false;
            }
        } catch (Exception ignored) {
            // Fail open: an unclassified entity always takes the vanilla path.
        }
        return original.call(distanceManager, chunkKey);
    }
}
