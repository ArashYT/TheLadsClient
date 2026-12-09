package com.thelads.core.v26_2.mixin;

import com.thelads.core.client.pack.PackAssetMask;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Skips redundant model discovery and baking in {@link ModelManager} during a pack-switch or
 * server-pack reload when neither models/blockstates/items nor textures/atlases changed.
 *
 * <p>Only skips when {@link PackAssetMask#shouldSkipTextures()} is also true so baked models
 * never retain stale sprite references after an atlas re-stitch.
 *
 * <p>Kill switch: {@code -Dlads.packAssetMask=false}.
 */
@Mixin(ModelManager.class)
public abstract class ModelManagerReloadMixin26 {
    @Unique private boolean lads$initialized = false;

    @Inject(method = "apply", at = @At("RETURN"))
    private void ladsMarkModelsInitialized(CallbackInfo ci) {
        this.lads$initialized = true;
    }

    @Inject(method = "reload", at = @At("HEAD"), cancellable = true)
    private void ladsSkipUnchangedModelReload(
            PreparableReloadListener.SharedState sharedState,
            Executor prepareExecutor,
            PreparableReloadListener.PreparationBarrier barrier,
            Executor applyExecutor,
            CallbackInfoReturnable<CompletableFuture<Void>> cir) {
        if (this.lads$initialized
                && PackAssetMask.shouldSkipModelsBlockstates()
                && PackAssetMask.shouldSkipTextures()) {
            cir.setReturnValue(barrier.wait(null));
        }
    }
}
