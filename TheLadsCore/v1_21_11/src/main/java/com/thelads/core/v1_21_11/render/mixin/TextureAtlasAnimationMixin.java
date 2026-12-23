package com.thelads.core.v1_21_11.render.mixin;

import com.mojang.blaze3d.textures.GpuTextureView;
import com.thelads.core.perf.BuiltInRender;
import com.thelads.core.v1_21_11.render.AnimationCopy12111;
import com.thelads.core.v1_21_11.render.AnimationStateLink12111;
import com.thelads.core.v1_21_11.render.AtlasProbeLink12111;
import com.thelads.core.v1_21_11.render.RenderProbe12111;
import java.util.List;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lads Kerria (1.8.5): the atlas's animation upload goes through AnimationCopy12111 (copies, the game's draws for the rest). */
@Mixin(TextureAtlas.class)
public abstract class TextureAtlasAnimationMixin implements AtlasProbeLink12111 {
    @Shadow private List<TextureAtlasSprite> sprites;
    @Shadow private List<SpriteContents.AnimationState> animatedTexturesStates;
    @Shadow private int maxMipLevel;
    @Shadow private GpuTextureView[] mipViews;
    @Shadow @Final private Identifier location;
    /** The animated sprites in the order of animatedTexturesStates, rebuilt whenever that list is replaced (atlas upload). */
    @Unique private List<TextureAtlasSprite> lads$animatedSprites = List.of();
    @Unique private Object lads$statesFor;
    @Unique private long lads$start;

    @Shadow protected abstract void uploadAnimationFrames();

    /** QA: animations held still while RenderProbe12111 compares frames. */
    @Inject(method = "cycleAnimationFrames", at = @At("HEAD"), cancellable = true)
    private void lads$hold(CallbackInfo ci) { if (RenderProbe12111.animationsHeld) ci.cancel(); }

    @Override public List<TextureAtlasSprite> lads$animatedSprites() { lads$sync(); return lads$animatedSprites; }
    @Override public int lads$maxMipLevel() { return maxMipLevel; }
    @Override public void lads$redrawAll() {
        for (SpriteContents.AnimationState state : animatedTexturesStates) ((AnimationStateLink12111) (Object) state).lads$markDirty();
        uploadAnimationFrames();
    }

    @Unique private void lads$sync() {
        if (lads$statesFor != animatedTexturesStates) {
            lads$statesFor = animatedTexturesStates;
            lads$animatedSprites = sprites.stream().filter(sprite -> sprite.contents().isAnimated()).toList();
        }
    }

    @Inject(method = "uploadAnimationFrames", at = @At("HEAD"), cancellable = true)
    private void lads$upload(CallbackInfo ci) {
        lads$sync();
        var texture = ((AbstractTexture) (Object) this).getTexture();
        if (AnimationCopy12111.uploadFrames(animatedTexturesStates, lads$animatedSprites, texture, maxMipLevel, mipViews, () -> "Animate " + location)) {
            ci.cancel();
            return;
        }
        lads$start = System.nanoTime();
    }

    /** The game's own upload ran: its CPU time, for the before/after numbers. */
    @Inject(method = "uploadAnimationFrames", at = @At("RETURN"))
    private void lads$timed(CallbackInfo ci) {
        BuiltInRender.animationNanos += System.nanoTime() - lads$start;
        BuiltInRender.animationTicks++;
    }
}
