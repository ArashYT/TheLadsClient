package com.thelads.core.v1_21_1.feature.packs.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.SpriteContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(SpriteContents.class)
public interface SpriteContentsAccessor121 {
    @Accessor("byMipLevel")
    NativeImage[] lads$getByMipLevel();
}
