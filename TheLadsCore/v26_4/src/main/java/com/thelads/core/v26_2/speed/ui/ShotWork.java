package com.thelads.core.v26_2.speed.ui;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.thelads.core.perf.speed.SpeedFeature;
import java.nio.ByteBuffer;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.util.ARGB;
import net.minecraft.util.Util;

/**
 * The pixel loop of a screenshot on a worker thread. The copy off the graphics card, the picture made from it and the thread
 * the receiver is called on are vanilla's.
 */
public final class ShotWork {
    private ShotWork() {}

    /** The task to queue behind the fence instead of {@code vanilla}, or {@code vanilla} itself. */
    public static Runnable task(Runnable vanilla, GpuBuffer copy, RenderTarget target, int shrink, Consumer<NativeImage> then) {
        if (!SpeedFeature.UI_SHOT_WORK.on() || shrink < 1) return vanilla;
        try {
            int width = target.width, height = target.height;
            if (copy.size() != 4L * width * height) return vanilla; // not the four-byte pixels read() expects
            return () -> start(vanilla, copy, width, height, shrink, then);
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.UI_SHOT_WORK, t);
            return vanilla;
        }
    }

    /** Game thread: map the copy, hand it to a worker, come back to unmap and deliver. */
    private static void start(Runnable vanilla, GpuBuffer copy, int width, int height, int shrink, Consumer<NativeImage> then) {
        GpuBufferSlice.MappedView view = null;
        try {
            view = copy.map(true, false);
            GpuBufferSlice.MappedView mapped = view;
            Util.ioPool().execute(() -> {
                NativeImage image = null;
                Throwable problem = null;
                try {
                    image = new NativeImage(width / shrink, height / shrink, false);
                    read(mapped.data(), image, width, shrink);
                } catch (Throwable t) {
                    problem = t;
                }
                NativeImage done = image;
                Throwable failure = problem;
                Minecraft.getInstance().execute(() -> {
                    mapped.close();
                    if (failure != null) {
                        if (done != null) done.close();
                        SpeedFeature.fail(SpeedFeature.UI_SHOT_WORK, failure);
                        vanilla.run(); // maps the untouched copy again and closes it
                        return;
                    }
                    copy.close();
                    then.accept(done);
                });
            });
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.UI_SHOT_WORK, t);
            if (view != null) view.close();
            vanilla.run();
        }
    }

    /** Vanilla's picture: rows turned upside down, opaque, each pixel the mean of a shrink by shrink block. */
    private static void read(ByteBuffer pixels, NativeImage image, int sourceWidth, int shrink) {
        int width = image.getWidth(), height = image.getHeight(), samples = shrink * shrink;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int color;
                if (shrink == 1) {
                    color = pixels.getInt((x + y * sourceWidth) * 4) | 0xFF000000;
                } else {
                    int red = 0, green = 0, blue = 0;
                    for (int i = 0; i < shrink; i++) {
                        for (int j = 0; j < shrink; j++) {
                            int pixel = pixels.getInt((x * shrink + i + (y * shrink + j) * sourceWidth) * 4);
                            red += ARGB.red(pixel);
                            green += ARGB.green(pixel);
                            blue += ARGB.blue(pixel);
                        }
                    }
                    color = ARGB.color(255, red / samples, green / samples, blue / samples);
                }
                image.setPixelABGR(x, height - y - 1, color);
            }
        }
    }
}
