package com.thelads.core.v1_21_11.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Better Resolution swaps the world render target for the world pass; 1.21.11 keeps it on Minecraft. */
@Mixin(Minecraft.class)
public interface MinecraftMainTargetAccessor {
    @Mutable @Accessor("mainRenderTarget")
    void lads$setMainRenderTarget(RenderTarget target);
}
