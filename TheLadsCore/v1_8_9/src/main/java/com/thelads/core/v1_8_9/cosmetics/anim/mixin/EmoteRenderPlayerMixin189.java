package com.thelads.core.v1_8_9.cosmetics.anim.mixin;

import com.thelads.core.client.cosmetics.anim.EmoteBody;
import com.thelads.core.client.cosmetics.anim.EmotePose;
import com.thelads.core.v1_8_9.cosmetics.anim.EmoteAnim189;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.model.ModelPlayer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.entity.RenderPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Emotes: the whole body's bounce moves the model space (armour, held items and the cape follow); the vanilla hand gets no emote. */
@Mixin(value = RenderPlayer.class, priority = 1100) // after the other setModelVisibilities hooks
public abstract class EmoteRenderPlayerMixin189 {
    @Inject(method = "preRenderCallback(Lnet/minecraft/client/entity/AbstractClientPlayer;F)V", at = @At("TAIL"), require = 1)
    private void ladsEmoteRoot(AbstractClientPlayer player, float partialTicks, CallbackInfo ci) {
        EmotePose emote = EmoteAnim189.pose(player);
        if (emote == null) return;
        float back = EmoteAnim189.body && player == Minecraft.getMinecraft().thePlayer ? EmoteBody.shift(emote) : 0;
        GlStateManager.translate(emote.root(0) / 16F, emote.root(1) / 16F, (emote.root(2) + back) / 16F);
    }

    /** First person body: no head in front of the camera (vanilla shows it again at the start of every call). */
    @Inject(method = "setModelVisibilities", at = @At("RETURN"), require = 1)
    private void ladsBodyHidesHead(AbstractClientPlayer player, CallbackInfo ci) {
        if (!EmoteAnim189.body || player != Minecraft.getMinecraft().thePlayer) return;
        ModelPlayer model = ((RenderPlayer) (Object) this).getMainModel();
        model.bipedHead.showModel = model.bipedHeadwear.showModel = false;
    }

    @Inject(method = {"renderRightArm", "renderLeftArm"}, at = @At("HEAD"), require = 2)
    private void ladsHandBegin(AbstractClientPlayer player, CallbackInfo ci) { EmoteAnim189.inHand = true; }

    @Inject(method = {"renderRightArm", "renderLeftArm"}, at = @At("RETURN"), require = 2)
    private void ladsHandEnd(AbstractClientPlayer player, CallbackInfo ci) { EmoteAnim189.inHand = false; }
}
