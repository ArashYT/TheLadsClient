package com.thelads.core.v1_21_11.mixin;

import com.thelads.core.client.pack.PackAssetMask;
import com.thelads.core.perf.PackDiscoveryCache;
import com.thelads.core.perf.ZipCentralDirIndex;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft.GameLoadCookie;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Coordinates the {@link PackAssetMask} lifecycle with {@code Minecraft.reloadResourcePacks}
 * in 1.21.11 so pack-switch reloads activate their diff mask while F3+T and startup reloads perform a full reload.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftReloadMixin12111 {
    @Inject(
        method = "reloadResourcePacks(ZLnet/minecraft/client/Minecraft$GameLoadCookie;)Ljava/util/concurrent/CompletableFuture;",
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
        method = "reloadResourcePacks(ZLnet/minecraft/client/Minecraft$GameLoadCookie;)Ljava/util/concurrent/CompletableFuture;",
        at = @At("RETURN")
    )
    private void ladsAfterReloadResourcePacks(
            boolean hasError,
            GameLoadCookie cookie,
            CallbackInfoReturnable<CompletableFuture<Void>> cir) {
        CompletableFuture<Void> future = cir.getReturnValue();
        if (future != null) {
            future.whenComplete((v, t) -> PackAssetMask.endReload());
        } else {
            PackAssetMask.endReload();
        }
    }
}
