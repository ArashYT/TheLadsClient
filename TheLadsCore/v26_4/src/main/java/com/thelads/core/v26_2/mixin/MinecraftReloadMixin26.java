package com.thelads.core.v26_2.mixin;

import com.thelads.core.client.pack.PackAssetMask;
import com.thelads.core.perf.PackDiscoveryCache;
import com.thelads.core.perf.ZipCentralDirIndex;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.GameLoadCookie;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Coordinates the {@link PackAssetMask} lifecycle with {@code Minecraft.reloadResourcePacks}
 * in 26.4 so pack-switch and server-pack reloads activate their diff mask while F3+T,
 * error recovery, and startup reloads perform a full reload.
 *
 * <p>Priority 500 ensures {@link PackAssetMask#onReloadStart()} runs before EMF's
 * {@code MixinResourceReloadStart} on {@code reloadResourcePacks(HEAD)}.
 */
@Mixin(value = Minecraft.class, priority = 500)
public abstract class MinecraftReloadMixin26 {
    @Inject(
        method = "reloadResourcePacks(ZLnet/minecraft/client/GameLoadCookie;)Ljava/util/concurrent/CompletableFuture;",
        at = @At("HEAD")
    )
    private void ladsBeforeReloadResourcePacks(
            boolean hasError,
            GameLoadCookie cookie,
            CallbackInfoReturnable<CompletableFuture<Void>> cir) {
        if (hasError) {
            PackAssetMask.endReload();
            PackDiscoveryCache.clear();
            ZipCentralDirIndex.clear();
        } else {
            PackAssetMask.onReloadStart();
            if (!PackAssetMask.isPackSwitchReload()) {
                PackDiscoveryCache.clear();
                ZipCentralDirIndex.clear();
            }
        }
    }

    @Inject(
        method = "reloadResourcePacks(ZLnet/minecraft/client/GameLoadCookie;)Ljava/util/concurrent/CompletableFuture;",
        at = @At("RETURN")
    )
    private void ladsAfterReloadResourcePacks(
            boolean hasError,
            GameLoadCookie cookie,
            CallbackInfoReturnable<CompletableFuture<Void>> cir) {
        CompletableFuture<Void> future = cir.getReturnValue();
        if (future != null) {
            future.whenComplete((v, t) -> {
                if (t != null) {
                    PackAssetMask.endReload();
                }
            });
        } else {
            PackAssetMask.endReload();
        }
    }

    @Inject(method = "onResourceLoadFinished", at = @At("TAIL"))
    private void ladsOnResourceLoadFinishedTail(GameLoadCookie cookie, org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        PackAssetMask.endReload();
    }
}
