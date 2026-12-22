package com.thelads.core.v1_21_1.render.mixin;

import com.thelads.core.perf.BuiltInRender;
import com.thelads.core.v1_21_1.render.AnimationCache121;
import com.thelads.core.v1_21_1.render.AtlasProbeLink121;
import com.thelads.core.v1_21_1.render.RenderProbe121;
import java.util.Map;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import com.thelads.core.v1_21_1.render.PboUpload121;
import com.thelads.core.v1_21_1.render.SpriteAtlasLink121;
import java.util.List;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.TextureAtlas;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lads Kerria (1.8.5): tells each stitched sprite its atlas, and marks the atlas whose animations are ticking. */
@Mixin(TextureAtlas.class)
public abstract class TextureAtlasAnimationMixin implements AtlasProbeLink121 {
    @Shadow private List<SpriteContents> sprites;
    @Shadow private Map<ResourceLocation, TextureAtlasSprite> texturesByName;
    @Shadow private int width;
    @Shadow private int height;
    @Shadow private int mipLevel;
    @org.spongepowered.asm.mixin.Unique private long lads$start;

    @Override public int lads$width() { return width; }
    @Override public int lads$height() { return height; }
    @Override public int lads$mipLevel() { return mipLevel; }
    @Override public List<TextureAtlasSprite> lads$animatedSprites() {
        return texturesByName.values().stream().filter(sprite -> sprite.contents().getUniqueFrames().count() > 1).toList();
    }

    @Inject(method = "upload(Lnet/minecraft/client/renderer/texture/SpriteLoader$Preparations;)V", at = @At("RETURN"))
    private void lads$link(SpriteLoader.Preparations preparations, CallbackInfo ci) {
        int atlas = ((AbstractTexture) (Object) this).getId();
        for (SpriteContents contents : sprites) ((SpriteAtlasLink121) contents).lads$atlas(atlas);
    }

    @Inject(method = "cycleAnimationFrames()V", at = @At("HEAD"), cancellable = true)
    private void lads$tickStart(CallbackInfo ci) {
        if (RenderProbe121.animationsHeld) { ci.cancel(); return; } // QA: animations held still for a comparison
        lads$start = System.nanoTime();
        AnimationCache121.cyclingAtlas = ((AbstractTexture) (Object) this).getId();
    }

    @Inject(method = "cycleAnimationFrames()V", at = @At("RETURN"))
    private void lads$tickEnd(CallbackInfo ci) {
        AnimationCache121.cyclingAtlas = 0;
        PboUpload121.endTick();
        BuiltInRender.animationNanos += System.nanoTime() - lads$start;
        BuiltInRender.animationTicks++;
    }
}
