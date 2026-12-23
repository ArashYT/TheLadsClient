package com.thelads.core.v1_21_11.mixin;

import com.thelads.core.client.pack.PackAssetMask;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.client.renderer.ShaderManager;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Skips recompiling all render pipelines and post-processing chains in ShaderManager's reload during a 1.21.11 resource-pack switch
 * when none of the added, removed, or reordered packs contain shaders. reload is final in SimplePreparableReloadListener, so the hook
 * sits there and acts on the ShaderManager only; it counts as initialized once a whole reload of it has succeeded.
 */
@Mixin(SimplePreparableReloadListener.class)
public abstract class ShaderManagerReloadMixin12111 {
    @Unique private volatile boolean lads$initialized = false;

    @Inject(method = "reload", at = @At("RETURN"), require = 1)
    private void ladsMarkInitialized(
            PreparableReloadListener.SharedState sharedState,
            Executor prepareExecutor,
            PreparableReloadListener.PreparationBarrier barrier,
            Executor applyExecutor,
            CallbackInfoReturnable<CompletableFuture<Void>> cir) {
        if ((Object) this instanceof ShaderManager) cir.getReturnValue().thenRun(() -> this.lads$initialized = true);
    }

    @Inject(method = "reload", at = @At("HEAD"), cancellable = true, require = 1)
    private void ladsSkipUnchangedShaderReload(
            PreparableReloadListener.SharedState sharedState,
            Executor prepareExecutor,
            PreparableReloadListener.PreparationBarrier barrier,
            Executor applyExecutor,
            CallbackInfoReturnable<CompletableFuture<Void>> cir) {
        if (this.lads$initialized && PackAssetMask.shouldSkipShaders()) {
            cir.setReturnValue(barrier.wait(null));
        }
    }
}
