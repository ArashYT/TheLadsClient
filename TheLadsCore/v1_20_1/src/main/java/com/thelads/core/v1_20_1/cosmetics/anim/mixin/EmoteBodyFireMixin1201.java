package com.thelads.core.v1_20_1.cosmetics.anim.mixin;

import com.thelads.core.v1_20_1.cosmetics.anim.EmoteAnim1201;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A burning player has vanilla's screen overlay already: no flames around the first-person camera. */
@Mixin(EntityRenderDispatcher.class)
public class EmoteBodyFireMixin1201 {
    @Inject(method = "renderFlame", at = @At("HEAD"), cancellable = true)
    private void lads$emoteBody(CallbackInfo callback) {
        if (EmoteAnim1201.body) callback.cancel();
    }
}
