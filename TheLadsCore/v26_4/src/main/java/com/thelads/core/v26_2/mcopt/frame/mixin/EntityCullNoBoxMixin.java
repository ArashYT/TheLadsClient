package com.thelads.core.v26_2.mcopt.frame.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.thelads.core.client.hypixel.CrowdPlayerHider;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The Pit crowd hider (mixin/EntityRenderDispatcherMixin) without a cancellable callback on every entity. */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityCullNoBoxMixin {
    @ModifyReturnValue(method = "shouldRender(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/culling/Frustum;DDDF)Z",
            at = @At("RETURN"), require = 0)
    private boolean lads$cullPitCrowdFast(boolean visible, @Local(argsOnly = true) Entity entity) {
        if (!(entity instanceof Avatar) || !visible) return visible;
        return !CrowdPlayerHider.shouldHidePitPlayer(entity == Minecraft.getInstance().player, entity.getX(), entity.getY(), entity.getZ());
    }
}
