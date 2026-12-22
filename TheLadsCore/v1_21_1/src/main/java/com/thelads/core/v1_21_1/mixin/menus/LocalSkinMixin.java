package com.thelads.core.v1_21_1.mixin.menus;

import com.thelads.core.v1_21_1.feature.LocalSkins121;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The skin picked in the Skin changer replaces the signed-in account's own skin on this client only. */
@Mixin(AbstractClientPlayer.class)
public class LocalSkinMixin {
    @Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
    private void ladsLocalSkin(CallbackInfoReturnable<PlayerSkin> cir) {
        PlayerSkin real = cir.getReturnValue();
        var local = LocalSkins121.current();
        boolean own = local != null && ladsIsLocalAccount();
        if (com.thelads.core.client.NickHider.isEnabled() && com.thelads.core.client.NickHider.shouldHideSkin(((AbstractClientPlayer) (Object) this).getUUID(), ladsIsLocalAccount())) {
            // Only the skin texture is replaced (cape and elytra stay); a picked local skin still decides the arm model.
            PlayerSkin hidden = net.minecraft.client.resources.DefaultPlayerSkin.get(((AbstractClientPlayer) (Object) this).getUUID());
            cir.setReturnValue(new PlayerSkin(hidden.texture(), null, real.capeTexture(), real.elytraTexture(),
                own ? (local.slim() ? PlayerSkin.Model.SLIM : PlayerSkin.Model.WIDE) : real.model(), real.secure()));
            return;
        }
        if (own) cir.setReturnValue(new PlayerSkin(local.texture(), null, real.capeTexture(), real.elytraTexture(),
            local.slim() ? PlayerSkin.Model.SLIM : PlayerSkin.Model.WIDE, real.secure()));
    }

    @Unique
    private boolean ladsIsLocalAccount() {
        var player = (AbstractClientPlayer) (Object) this;
        return player.getUUID().equals(Minecraft.getInstance().getUser().getProfileId());
    }
}
