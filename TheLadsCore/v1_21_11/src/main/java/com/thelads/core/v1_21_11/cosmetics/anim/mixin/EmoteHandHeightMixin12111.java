package com.thelads.core.v1_21_11.cosmetics.anim.mixin;

import com.thelads.core.v1_21_11.cosmetics.anim.EmoteAnim12111;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While the local player's emote moves the arms, the normal hand/item lowers as for an item swap; afterwards vanilla raises it again. */
@Mixin(ItemInHandRenderer.class)
public class EmoteHandHeightMixin12111 {
    @Shadow private float mainHandHeight, oMainHandHeight, offHandHeight, oOffHandHeight;

    @Inject(method = "tick", at = @At("TAIL"))
    private void lads$emoteLowersHands(CallbackInfo callback) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !EmoteAnim12111.handsDown(player)) return;
        mainHandHeight = Math.max(0, oMainHandHeight - 0.4f);
        offHandHeight = Math.max(0, oOffHandHeight - 0.4f);
    }
}
