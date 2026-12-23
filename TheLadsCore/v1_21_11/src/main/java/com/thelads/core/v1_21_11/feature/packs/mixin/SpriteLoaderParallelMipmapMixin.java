package com.thelads.core.v1_21_11.feature.packs.mixin;

import com.thelads.core.v1_21_11.feature.packs.ParallelMipmaps12111;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Parallelizes per-sprite {@code increaseMipLevel} in {@link SpriteLoader#stitch} across the
 * resource-reload executor. Off with {@code -Dlads.parallelMipmaps=false}.
 */
@Mixin(SpriteLoader.class)
public abstract class SpriteLoaderParallelMipmapMixin {
    @Unique
    private static final CompletableFuture<Void> LADS$DEFERRED = CompletableFuture.completedFuture(null);

    @Shadow
    @Final
    private Identifier location;

    @Redirect(
            method = "stitch",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/concurrent/CompletableFuture;runAsync(Ljava/lang/Runnable;Ljava/util/concurrent/Executor;)Ljava/util/concurrent/CompletableFuture;"
            )
    )
    private CompletableFuture<Void> lads$deferSerialMipmaps(Runnable task, Executor executor) {
        if (!ParallelMipmaps12111.shouldIntercept()) {
            return CompletableFuture.runAsync(task, executor);
        }
        return LADS$DEFERRED;
    }

    @Inject(method = "stitch", at = @At("RETURN"), cancellable = true)
    private void lads$scheduleParallelMipmaps(
            List<SpriteContents> sprites,
            int maxMipLevel,
            Executor executor,
            CallbackInfoReturnable<SpriteLoader.Preparations> cir) {
        SpriteLoader.Preparations prep = cir.getReturnValue();
        if (prep == null || prep.readyForUpload() != LADS$DEFERRED) {
            return;
        }
        CompletableFuture<Void> ready = ParallelMipmaps12111.scheduleMipmaps(
                this.location, prep.regions(), prep.mipLevel(), executor);
        cir.setReturnValue(new SpriteLoader.Preparations(
                prep.width(), prep.height(), prep.mipLevel(), prep.missing(), prep.regions(), ready));
    }
}
