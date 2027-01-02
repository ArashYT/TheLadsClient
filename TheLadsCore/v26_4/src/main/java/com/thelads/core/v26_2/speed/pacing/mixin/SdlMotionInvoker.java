package com.thelads.core.v26_2.speed.pacing.mixin;

import com.mojang.blaze3d.platform.SDLEventHandler;
import com.thelads.core.v26_2.speed.SpeedMixin;
import org.lwjgl.sdl.SDL_Event;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@SpeedMixin(feature = "pacing.mouseLate", rivals = {"ixeris"})
@Mixin(SDLEventHandler.class)
public interface SdlMotionInvoker {
    @Invoker("handleMouseMotionEvent")
    void lads$speed$pacing$motion(SDL_Event event);
}
