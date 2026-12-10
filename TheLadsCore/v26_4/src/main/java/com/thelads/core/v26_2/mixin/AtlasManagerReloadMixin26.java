package com.thelads.core.v26_2.mixin;

import com.thelads.core.client.pack.PackAssetMask;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.resources.model.sprite.AtlasManager;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Skips redundant atlas stitching and GPU upload in {@link AtlasManager} during a pack-switch
 * or server-pack reload when no textures or atlas definitions changed and the mipmap level is
 * unchanged, while completing {@link AtlasManager#PENDING_STITCH} futures with the live sprite
 * preparations so downstream listeners remain valid.
 *
 * <p>Kill switch: {@code -Dlads.packAssetMask=false}.
 */
@Mixin(AtlasManager.class)
public abstract class AtlasManagerReloadMixin26 {
    @Shadow @Final private Map<Identifier, ?> atlasById;
    @Shadow private int maxMipmapLevels;

    @Unique private boolean lads$initialized = false;
    @Unique private int lads$lastMipLevel = -1;
    @Unique private Map<Identifier, SpriteLoader.Preparations> lads$lastPreps = Map.of();

    @Inject(method = "updateSpriteMaps", at = @At("RETURN"))
    private void ladsRecordAtlasPreparations(AtlasManager.PendingStitchResults pending, CallbackInfo ci) {
        Map<Identifier, SpriteLoader.Preparations> snapshot = new HashMap<>(this.atlasById.size());
        for (Identifier id : this.atlasById.keySet()) {
            SpriteLoader.Preparations prep = pending.get(id).getNow(null);
            if (prep != null) {
                snapshot.put(id, prep);
            }
        }
        this.lads$lastPreps = snapshot;
        this.lads$lastMipLevel = this.maxMipmapLevels;
        this.lads$initialized = true;
    }

    @Inject(method = "reload", at = @At("HEAD"), cancellable = true)
    private void ladsSkipUnchangedAtlasReload(
            PreparableReloadListener.SharedState sharedState,
            Executor prepareExecutor,
            PreparableReloadListener.PreparationBarrier barrier,
            Executor applyExecutor,
            CallbackInfoReturnable<CompletableFuture<Void>> cir) {
        if (!this.lads$initialized
                || !PackAssetMask.shouldSkipTextures()
                || this.maxMipmapLevels != this.lads$lastMipLevel
                || this.lads$lastPreps.size() != this.atlasById.size()) {
            return;
        }
        AtlasManager.PendingStitchResults pending = sharedState.get(AtlasManager.PENDING_STITCH);
        if (pending == null) {
            return;
        }
        for (Identifier id : this.atlasById.keySet()) {
            if (!this.lads$lastPreps.containsKey(id)) {
                return;
            }
        }
        for (Identifier id : this.atlasById.keySet()) {
            pending.get(id).complete(this.lads$lastPreps.get(id));
        }
        cir.setReturnValue(barrier.wait(null));
    }
}
