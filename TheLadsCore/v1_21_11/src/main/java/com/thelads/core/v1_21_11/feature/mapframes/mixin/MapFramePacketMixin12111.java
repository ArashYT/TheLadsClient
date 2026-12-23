package com.thelads.core.v1_21_11.feature.mapframes.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import com.thelads.core.perf.MapFrameOpacityCache;
import com.thelads.core.perf.MapFrames;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.resources.MapTextureManager;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundMapItemDataPacket;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Map frames: a map packet with markers only (no colour patch) does not force a 128x128 texture
 * re-upload; packets carrying a colour patch invalidate the per-{@link MapId} opacity cache.
 */
@Mixin(ClientPacketListener.class)
abstract class MapFramePacketMixin12111 {
    @Inject(method = "handleLogin", at = @At("HEAD"))
    private void lads$clearOpacityOnLogin(ClientboundLoginPacket packet, CallbackInfo ci) {
        MapFrameOpacityCache.clear();
    }

    @WrapWithCondition(method = "handleMapItemData", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/resources/MapTextureManager;update(Lnet/minecraft/world/level/saveddata/maps/MapId;Lnet/minecraft/world/level/saveddata/maps/MapItemSavedData;)V"))
    private boolean lads$mapUpload(MapTextureManager manager, MapId id, MapItemSavedData data, @Local(argsOnly = true) ClientboundMapItemDataPacket packet) {
        if (packet.colorPatch().isPresent()) {
            if (id != null) {
                MapFrameOpacityCache.invalidate(id.id());
            }
            return true;
        }
        if (!MapFrames.enabled()) return true;
        MapFrames.skippedUpload();
        return false;
    }
}
