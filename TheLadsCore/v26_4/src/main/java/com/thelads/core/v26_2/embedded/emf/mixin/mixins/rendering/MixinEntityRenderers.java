package com.thelads.core.v26_2.embedded.emf.mixin.mixins.rendering;

import com.google.common.collect.ImmutableMap;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.world.entity.EntityType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.thelads.core.v26_2.embedded.emf.EMFManager;
import com.thelads.core.v26_2.embedded.emf.utils.UEntityTypes;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.core.Holder;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.util.Map;

@Mixin(EntityRenderers.class)
public class MixinEntityRenderers {

    // 26.4 builds renderers from the ENTITY_RENDERER registry in a plain loop, there is no per type lambda anymore
    @Inject(method = "createEntityRenderers", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/EntityRendererProvider;create(Lnet/minecraft/client/renderer/entity/EntityRendererProvider$Context;)Lnet/minecraft/client/renderer/entity/EntityRenderer;"))
    private static void emf$locateTransient(final EntityRendererProvider.Context context, final CallbackInfoReturnable<Map<EntityType<?>, EntityRenderer<?, ?>>> cir, @Local Holder.Reference<EntityType<?>> holder) {
        emf$markLoading(holder.value());
    }
    
    @Inject(method = "createEntityRenderers", at = @At(value = "RETURN"))
    private static void emf$reset(final EntityRendererProvider.Context context, final CallbackInfoReturnable<Map<EntityType<?>, EntityRenderer<?, ?>>> cir) {
        EMFManager.getInstance().currentSpecifiedModelLoading.set("");
    }

    @Unique
    private static void emf$markLoading(final EntityType<?> entityType) {
        EMFManager.getInstance().currentSpecifiedModelLoading.set(UEntityTypes.getSpecifiedModel(entityType));
    }
}
