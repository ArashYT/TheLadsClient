package com.thelads.core.v1_21_11.feature.flashback.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.moulberry.flashback.combo_options.VideoCodec;
import com.moulberry.flashback.exporting.EncoderQuirks;
import com.moulberry.flashback.exporting.ExportSettings;
import com.moulberry.flashback.exporting.VideoWriter;
import com.thelads.core.modules.FlashbackModule;
import com.thelads.core.v1_21_11.feature.flashback.NativeFlashback;
import java.util.Arrays;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** The GPU encoder for an OpenH264 export, with a restart exactly as asked when it does not start. */
@Mixin(targets = "com.moulberry.flashback.exporting.ExportJob")
abstract class ExportJobMixin {
    @WrapMethod(method = "createVideoWriter")
    private static VideoWriter lads$gpuEncoder(ExportSettings settings, String file, Operation<VideoWriter> original) {
        String gpu = lads$promoted(settings);
        if (gpu == null) return original.call(settings, file);
        try {
            NativeFlashback.encoderOverride = gpu;
            VideoWriter writer = original.call(settings, file);
            NativeFlashback.LOGGER.info("Flashback Settings: exporting with {} instead of {}", gpu, settings.encoder());
            return writer;
        } catch (Throwable failure) {
            // Fail-safe: the export starts again exactly as asked.
            NativeFlashback.LOGGER.warn("Flashback Settings: {} did not start; exporting with {}", gpu, settings.encoder(), failure);
            NativeFlashback.encoderOverride = null;
            return original.call(settings, file);
        } finally {
            NativeFlashback.encoderOverride = null;
        }
    }

    /** OpenH264 to a GPU encoder Flashback found working, unless that encoder would resize this frame. */
    @Unique
    private static String lads$promoted(ExportSettings settings) {
        if (!NativeFlashback.gpuEncoder()) return null;
        String gpu = FlashbackModule.promotedEncoder(settings.encoder(), Arrays.asList(VideoCodec.H264.getEncoders()));
        if (gpu == null) return null;
        int width = settings.resolutionX(), height = settings.resolutionY();
        boolean fits = Math.min(width, height) >= EncoderQuirks.minimumFrameSize(gpu) && Math.max(width, height) <= EncoderQuirks.maximumFrameSize(gpu)
            && (long) width * height <= EncoderQuirks.maximumFrameArea(gpu);
        return fits ? gpu : null;
    }
}
