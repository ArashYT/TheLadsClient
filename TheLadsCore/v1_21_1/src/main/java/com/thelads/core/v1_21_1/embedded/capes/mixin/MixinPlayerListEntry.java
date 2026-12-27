// Adapted from Capes 1.5.4+1.21 by Cael (LGPL-2.1-only); modified by The Lads: remapped to Mojang mappings and repackaged into Lads Core.
package com.thelads.core.v1_21_1.embedded.capes.mixin;

import com.mojang.authlib.GameProfile;
import com.thelads.core.client.cosmetics.wearables.CosmeticItem;
import com.thelads.core.client.cosmetics.wearables.CosmeticLibrary;
import com.thelads.core.client.cosmetics.wearables.CosmeticSlot;
import com.thelads.core.client.cosmetics.wearables.CosmeticsManager;
import com.thelads.core.v1_21_1.cosmetics.wearables.CosmeticsWearablesLayer121;
import com.thelads.core.v1_21_1.embedded.capes.CapeConfig;
import com.thelads.core.v1_21_1.embedded.capes.Capes;
import com.thelads.core.v1_21_1.embedded.capes.handler.PlayerHandler;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Supplier;

@Mixin(PlayerInfo.class)
public class MixinPlayerListEntry {
    @Shadow @Final private GameProfile profile;

    @Inject(method = "createSkinLookup", at = @At("HEAD"))
    private static void loadTextures(GameProfile profile, CallbackInfoReturnable<Supplier<PlayerSkin>> cir) {
        PlayerHandler.onLoadTexture(profile);
    }

    @Inject(method = "getSkin", at = @At("TAIL"), cancellable = true)
    private void getCapeTexture(CallbackInfoReturnable<PlayerSkin> cir) {
        // A Lads cape comes first, as on every other version.
        CosmeticsManager manager = CosmeticsManager.get();
        if (profile.getId() != null && manager.shouldRender(profile.getId(), CosmeticSlot.CAPE)) {
            String capeId = manager.getEquippedCape(profile.getId());
            CosmeticItem item = capeId == null || capeId.isEmpty() || "none".equals(capeId) ? null : CosmeticLibrary.get(capeId);
            if (item != null && item.texturePath() != null) {
                PlayerSkin old = cir.getReturnValue();
                cir.setReturnValue(new PlayerSkin(old.texture(), old.textureUrl(),
                        CosmeticsWearablesLayer121.getResource(item.texturePath()), old.elytraTexture(), old.model(), old.secure()));
                return;
            }
        }
        PlayerHandler handler = PlayerHandler.fromProfile(profile);
        if (handler.getHasCape()) {
            CapeConfig config = Capes.getConfig();
            PlayerSkin oldTextures = cir.getReturnValue();
            ResourceLocation capeTexture = handler.getCape();
            ResourceLocation elytraTexture = handler.getHasElytraTexture() && config.getEnableElytraTexture() ? capeTexture : ResourceLocation.parse("textures/entity/elytra.png");
            PlayerSkin newTextures = new PlayerSkin(
                    oldTextures.texture(), oldTextures.textureUrl(),
                    capeTexture, elytraTexture,
                    oldTextures.model(), oldTextures.secure());
            cir.setReturnValue(newTextures);
        }
    }



}
