package com.thelads.core.v1_8_9.mixin;

import java.util.Map;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.ITextureObject;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.util.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 1.8.9 frees a deleted texture on the graphics card only: the manager keeps the object, and a DynamicTexture holds all its pixels
 * (a screenshot is several MB). Newer versions drop the entry too.
 */
@Mixin(TextureManager.class)
public abstract class TextureManagerMixin189 {
    @Shadow @Final private Map<ResourceLocation, ITextureObject> mapTextureObjects;

    @Inject(method = "deleteTexture", at = @At("RETURN"), require = 1)
    private void ladsForgetDeleted(ResourceLocation location, CallbackInfo ci) {
        if (mapTextureObjects.get(location) instanceof DynamicTexture) mapTextureObjects.remove(location);
    }
}
