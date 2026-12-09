package com.thelads.core.v26_2.embedded.emf.mixin.mixins;

import com.thelads.core.client.pack.PackAssetMask;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.thelads.core.v26_2.embedded.emf.EMF;
import com.thelads.core.v26_2.embedded.emf.EMFManager;
import com.thelads.core.v26_2.embedded.emf.models.EMFModelHandler;

@Mixin(Minecraft.class)
public abstract class MixinResourceReloadStart {
    @Unique private static boolean lads$emfInitialized = false;

    @Inject(
            method = "reloadResourcePacks(ZLnet/minecraft/client/GameLoadCookie;)Ljava/util/concurrent/CompletableFuture;",
            at = @At("HEAD"))
    private void emf$reloadStart(CallbackInfoReturnable<Float> cir) {
        if (lads$emfInitialized && PackAssetMask.shouldSkipCemRandomEntities()) {
            EMFManager manager = EMFManager.getInstanceOrNull();
            if (manager != null) {
                EMFModelHandler handler = manager.getModelHandler();
                if (handler != null) {
                    handler.resetLayerAttempts();
                }
            }
            return;
        }
        EMF.isLoadingPhase = true;
        if (EMF.testForForgeLoadingError()) return;
        EMFManager.resetInstance();
        lads$emfInitialized = true;
    }

}


