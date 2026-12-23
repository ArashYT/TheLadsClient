package com.thelads.core.v1_21_11.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.systems.RenderSystem;
import com.thelads.core.modules.TimeChangerModule;
import java.util.function.LongSupplier;
import net.minecraft.world.timeline.AttributeTrackSampler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Time Changer on 1.21.11: the timelines behind the sun and moon angle, sky colour and daylight read the day time on the render
 * thread as the chosen time on the real day. The integrated server's samplers (server thread), the stored world time and every other
 * reader (the Time and Day HUD lines, Better F3) keep the real time.
 */
@Mixin(AttributeTrackSampler.class)
public abstract class TimeChangerMixin {
    @WrapOperation(method = "applyTimeBased", at = @At(value = "INVOKE", target = "Ljava/util/function/LongSupplier;getAsLong()J"), require = 1)
    private long lads$timeChanger(LongSupplier dayTime, Operation<Long> original) {
        long real = original.call(dayTime);
        if (!RenderSystem.isOnRenderThread()) return real;
        TimeChangerModule changer = TimeChangerModule.get();
        return changer != null && changer.isEnabled() ? changer.time(real) : real;
    }
}
