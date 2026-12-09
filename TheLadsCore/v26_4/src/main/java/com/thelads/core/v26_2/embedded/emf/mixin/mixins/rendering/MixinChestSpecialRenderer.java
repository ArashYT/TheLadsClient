package com.thelads.core.v26_2.embedded.emf.mixin.mixins.rendering;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.renderer.special.ChestSpecialRenderer;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import com.thelads.core.v26_2.embedded.emf.EMF;
import com.thelads.core.v26_2.embedded.emf.EMFManager;

/**
 * Marks copper chest item / special renderers as {@code copper_chest} while baking, to match the copper chest
 * block entity models from {@link MixinChestRenderer}.
 */
@Mixin(ChestSpecialRenderer.Unbaked.class)
public class MixinChestSpecialRenderer {

    @Shadow @Final private Identifier texture;

    @WrapMethod(method =
            "bake(Lnet/minecraft/client/renderer/special/SpecialModelRenderer$BakingContext;)Lnet/minecraft/client/renderer/special/ChestSpecialRenderer;"
    )
    private ChestSpecialRenderer emf$markCopper(final SpecialModelRenderer.BakingContext context, final Operation<ChestSpecialRenderer> original) {
        if (EMF.testForForgeLoadingError() || texture == null || !texture.getPath().contains("copper")) {
            return original.call(context);
        }
        var specified = EMFManager.getInstance().currentSpecifiedModelLoading;
        String previous = specified.get();
        try {
            specified.set("copper_chest");
            return original.call(context);
        } finally {
            specified.set(previous);
        }
    }
}
