package com.thelads.core.v1_21_1.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.thelads.core.v1_21_1.compat.ItemRenderModels121;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.resources.model.ModelResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Same model instance for the same key during one item render, see {@link ItemRenderModels121}. */
@Mixin(ModelManager.class)
public abstract class StableModelManagerMixin121 {
    @ModifyReturnValue(
        method = "getModel(Lnet/minecraft/client/resources/model/ModelResourceLocation;)Lnet/minecraft/client/resources/model/BakedModel;",
        at = @At("RETURN")
    )
    private BakedModel lads$stableModel(BakedModel model, ModelResourceLocation key) {
        return ItemRenderModels121.stable(key, model);
    }
}
