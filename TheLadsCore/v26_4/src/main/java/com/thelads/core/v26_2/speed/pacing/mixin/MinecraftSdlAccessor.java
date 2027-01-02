package com.thelads.core.v26_2.speed.pacing.mixin;

import com.mojang.blaze3d.platform.SDLEventHandler;
import com.thelads.core.v26_2.speed.SpeedMixin;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@SpeedMixin(feature = "pacing.mouseLate", rivals = {"ixeris"})
@Mixin(Minecraft.class)
public interface MinecraftSdlAccessor {
    @Accessor("sdlEventHandler")
    SDLEventHandler lads$speed$pacing$sdlEvents();
}
