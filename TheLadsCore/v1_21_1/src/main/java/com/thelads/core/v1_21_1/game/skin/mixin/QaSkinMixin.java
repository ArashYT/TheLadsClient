package com.thelads.core.v1_21_1.game.skin.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.thelads.core.v1_21_1.game.skin.SkinLayers121;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** QA only (inert outside QA runs): players wear QaSkin's checkerboard outer layers so 3D layers stand out in captures. */
@Mixin(AbstractClientPlayer.class)
abstract class QaSkinMixin {
    @ModifyReturnValue(method = "getSkin", at = @At("RETURN"))
    private PlayerSkin lads$qaSkin(PlayerSkin original) {
        ResourceLocation skin = SkinLayers121.qaSkin();
        boolean wide = SkinLayers121.qaWide();
        if (skin == null && !wide) return original;
        return new PlayerSkin(skin != null ? skin : original.texture(), original.textureUrl(), original.capeTexture(),
                original.elytraTexture(), wide ? PlayerSkin.Model.WIDE : original.model(), original.secure());
    }
}
