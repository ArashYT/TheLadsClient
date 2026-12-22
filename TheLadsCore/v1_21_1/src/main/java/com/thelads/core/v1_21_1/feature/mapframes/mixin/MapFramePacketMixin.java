package com.thelads.core.v1_21_1.feature.mapframes.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import com.thelads.core.perf.MapFrames;
import net.minecraft.client.gui.MapRenderer;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundMapItemDataPacket;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Map frames: a map packet with markers only (no colour patch) does not flag the map texture for a full 128x128 re-upload. */
@Mixin(ClientPacketListener.class)
abstract class MapFramePacketMixin {
    @WrapWithCondition(method = "handleMapItemData", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/MapRenderer;update(Lnet/minecraft/world/level/saveddata/maps/MapId;Lnet/minecraft/world/level/saveddata/maps/MapItemSavedData;)V"))
    private boolean lads$mapUpload(MapRenderer renderer, net.minecraft.world.level.saveddata.maps.MapId id, MapItemSavedData data, @Local(argsOnly = true) ClientboundMapItemDataPacket packet) {
        if (!MapFrames.enabled() || packet.colorPatch().isPresent()) return true;
        MapFrames.skippedUpload();
        return false;
    }
}
