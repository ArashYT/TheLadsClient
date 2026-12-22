package com.thelads.core.v1_21_11.feature.pvp.mixin;

import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Hit Color: the entity overlay texture, whose hurt rows PvpVisuals12111 repaints. */
@Mixin(OverlayTexture.class)
public interface OverlayTextureAccessor12111 {
    @Accessor("texture")
    DynamicTexture lads$texture();
}
