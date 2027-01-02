package com.thelads.core.v26_2.speed.mema.mixin;

import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.mema.LazyModels;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Ends lazy baking before the pixels it reads are freed. */
@SpeedMixin(feature = "mem.lazyModels", rivals = {"modernfix"})
@Mixin(TextureAtlas.class)
abstract class LazySheetMixin {
    @Shadow @Final private Identifier location;

    @Inject(method = "clearTextureData()V", at = @At("HEAD"))
    private void lads$speed$mema$sheetClearing(CallbackInfo ci) {
        LazyModels.sheetClearing(location);
    }
}
