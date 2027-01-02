package com.thelads.core.v26_2.speed.gpub;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuBuffer;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTexture;
import com.mojang.renderpearl.util.TextureViewAndSampler;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.perf.speed.gpub.StopLedger;

/**
 * gpu.stops: turns the game's objects into driver handles for the {@link StopLedger}. By handle and not by object, because several
 * buffer objects share one piece of driver memory. Any error ends in "everything stops", which is what the game does.
 */
public final class VulkanStops {
    private VulkanStops() {
    }

    public static void upload(StopKeeper keeper, GpuBufferSlice target, long size) {
        StopLedger ledger = keeper.lads$speed$gpub$ledger();
        try {
            long handle = handle(target.buffer());
            if (ledger.uploadClashes(handle, target.offset(), size)) keeper.lads$speed$gpub$stopNow();
            ledger.noteUpload(handle, target.offset(), size);
        } catch (Throwable t) {
            giveUp(ledger, t);
        }
    }

    public static void copy(StopKeeper keeper, GpuBufferSlice source, GpuBufferSlice target) {
        StopLedger ledger = keeper.lads$speed$gpub$ledger();
        try {
            long from = handle(source.buffer());
            long to = handle(target.buffer());
            long size = source.length(); // the game copies the source's length, whatever the target's is
            if (ledger.copyClashes(from, source.offset(), to, target.offset(), size)) keeper.lads$speed$gpub$stopNow();
            ledger.noteCopy(from, source.offset(), to, target.offset(), size);
        } catch (Throwable t) {
            giveUp(ledger, t);
        }
    }

    public static void picture(StopKeeper keeper, GpuTexture one, GpuTexture other) {
        StopLedger ledger = keeper.lads$speed$gpub$ledger();
        try {
            long first = handle(one);
            long second = handle(other);
            if (ledger.pictureClashes(first, second)) keeper.lads$speed$gpub$stopNow();
            ledger.notePicture(first, second);
        } catch (Throwable t) {
            giveUp(ledger, t);
        }
    }

    /** The pictures a new pass draws into. */
    public static void attachments(StopLedger ledger, RenderPassDescriptor descriptor) {
        try {
            var attachments = descriptor.attachments();
            for (int i = 0; i < attachments.size(); i++) {
                ledger.passPicture(handle(attachments.get(i).textureView().texture()));
            }
        } catch (Throwable t) {
            giveUp(ledger, t);
        }
    }

    public static void passBegins(VulkanCommandEncoder encoder) {
        if (SpeedFeature.GPU_STOPS.on() && encoder instanceof StopKeeper keeper) keeper.lads$speed$gpub$ledger().passWatched();
    }

    /** Anything a pass is given to read. */
    public static void bound(VulkanCommandEncoder encoder, Object value) {
        if (value == null || !(encoder instanceof StopKeeper keeper)) return;
        StopLedger ledger = keeper.lads$speed$gpub$ledger();
        if (!SpeedFeature.GPU_STOPS.on()) {
            ledger.loseTrack(); // it may be switched on again before the pass ends
            return;
        }
        try {
            switch (value) {
                case GpuBufferSlice slice -> ledger.passBuffer(handle(slice.buffer()));
                case GpuBuffer buffer -> ledger.passBuffer(handle(buffer));
                case TextureViewAndSampler sampled -> ledger.passPicture(handle(sampled.view().texture()));
                case GpuTextureView view -> ledger.passPicture(handle(view.texture()));
                default -> ledger.loseTrack();
            }
        } catch (Throwable t) {
            giveUp(ledger, t);
        }
    }

    private static long handle(GpuBuffer buffer) {
        return ((VulkanGpuBuffer) buffer).vkBuffer();
    }

    private static long handle(GpuTexture texture) {
        return ((VulkanGpuTexture) texture).vkImage();
    }

    private static void giveUp(StopLedger ledger, Throwable cause) {
        ledger.loseTrack();
        SpeedFeature.fail(SpeedFeature.GPU_STOPS, cause);
    }
}
