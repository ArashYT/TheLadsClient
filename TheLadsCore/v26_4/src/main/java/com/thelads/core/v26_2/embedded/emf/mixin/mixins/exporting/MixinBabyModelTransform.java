package com.thelads.core.v26_2.embedded.emf.mixin.mixins.exporting;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.thelads.core.v26_2.embedded.emf.EMF;

import net.minecraft.client.model.geom.builders.MeshDefinition;

// 26.4 removed BabyModelTransform, the small armor stand layers that used it now use ArmorStandModelTransformer
@Mixin(value = net.minecraft.client.model.ArmorStandModelTransformer.class, priority = 1001)
public class MixinBabyModelTransform {

    @Inject(method = "apply",
            at = @At(value = "HEAD"),cancellable = true)
    private void emf$cancel(final MeshDefinition meshDefinition, final CallbackInfoReturnable<MeshDefinition> cir) {
        if (EMF.tempDisableModelModifications){
            cir.setReturnValue(meshDefinition);
        }
    }
}
