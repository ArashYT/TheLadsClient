package com.thelads.core.v26_2.speed.boot.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.pipeline.GlslCompiler;
import com.mojang.blaze3d.pipeline.ShaderSource;
import com.mojang.renderpearl.api.device.DeviceInfo;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.boot.ShaderCache;
import java.nio.ByteBuffer;
import net.minecraft.client.renderer.ShaderDefines;
import org.lwjgl.system.MemoryUtil;
import org.spongepowered.asm.mixin.Mixin;

/** Method by vancevoj (Antimatter), rebuilt for Lads. See {@link ShaderCache}; the first kept modules are compared with fresh ones. */
@SpeedMixin(feature = "boot.shaderCache")
@Mixin(GlslCompiler.class)
abstract class GlslCompilerCacheMixin {
    @WrapMethod(method = "compileToSpv")
    private ByteBuffer lads$speed$boot$fromDisk(String name, String source, ShaderType type, ShaderDefines defines, ShaderSource includes,
            DeviceInfo device, Operation<ByteBuffer> own) {
        String key = ShaderCache.key(name, source, type, defines, includes, device);
        if (key == null) return own.call(name, source, type, defines, includes, device);
        ByteBuffer kept = ShaderCache.get(key);
        if (kept != null && !ShaderCache.check(defines)) return kept;
        ByteBuffer fresh;
        boolean same;
        try {
            fresh = own.call(name, source, type, defines, includes, device);
            same = kept == null || kept.equals(fresh);
        } finally {
            if (kept != null) MemoryUtil.memFree(kept);
        }
        if (!same) SpeedFeature.fail(SpeedFeature.BOOT_SHADER_CACHE, new IllegalStateException("kept shader differs from a fresh one: " + name));
        else if (kept == null) ShaderCache.put(key, fresh);
        return fresh;
    }
}
