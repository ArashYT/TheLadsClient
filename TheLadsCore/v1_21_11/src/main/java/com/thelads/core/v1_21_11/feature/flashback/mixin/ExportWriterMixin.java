package com.thelads.core.v1_21_11.feature.flashback.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.moulberry.flashback.exporting.ExportSettings;
import com.thelads.core.v1_21_11.feature.flashback.NativeFlashback;
import org.bytedeco.javacv.FFmpegFrameRecorder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Lads' Flashback export changes, made where Flashback opens its FFmpeg encoder: opaque PNG frames drop the alpha channel at the
 * chosen zlib level; an OpenH264 export can move to a working GPU encoder (chosen in ExportJobMixin).
 * 1.21.11: Flashback 0.39.10 opens the encoder in the writer's constructor. PNG sequences have their own writer there, so these
 * two PNG changes reach only the PNG codec in a video container.
 */
@Mixin(targets = "com.moulberry.flashback.exporting.AsyncFFmpegVideoWriter")
abstract class ExportWriterMixin {
    @WrapOperation(method = "<init>", at = @At(value = "INVOKE", target = "Lcom/moulberry/flashback/exporting/ExportSettings;encoder()Ljava/lang/String;"))
    private String lads$usedEncoder(ExportSettings settings, Operation<String> original) {
        String chosen = NativeFlashback.encoderOverride;
        return chosen != null ? chosen : original.call(settings);
    }

    @WrapOperation(method = "<init>", at = @At(value = "INVOKE",
        target = "Lcom/moulberry/flashback/exporting/PixelFormatHelper;getBestPixelFormat(Ljava/lang/String;Z)I"))
    private int lads$opaquePng(String encoder, boolean transparent, Operation<Integer> original) {
        // AV_PIX_FMT_RGB24: the frames are opaque, so the alpha channel is a quarter of the work and carries nothing.
        return !transparent && "png".equals(encoder) && NativeFlashback.exportChanges() ? 2 : original.call(encoder, transparent);
    }

    @WrapOperation(method = "<init>", at = @At(value = "INVOKE", target = "Lorg/bytedeco/javacv/FFmpegFrameRecorder;start()V"))
    private void lads$pngCompression(FFmpegFrameRecorder recorder, Operation<Void> original, @Local(argsOnly = true) ExportSettings settings) {
        // FFmpeg's PNG encoder already writes frames in parallel on every core; the zlib level is the size/speed choice left.
        String encoder = NativeFlashback.encoderOverride != null ? NativeFlashback.encoderOverride : settings.encoder();
        if ("png".equals(encoder) && NativeFlashback.exportChanges())
            recorder.setVideoOption("compression_level", Integer.toString(NativeFlashback.module().pngCompression.getIntValue()));
        original.call(recorder);
    }
}
