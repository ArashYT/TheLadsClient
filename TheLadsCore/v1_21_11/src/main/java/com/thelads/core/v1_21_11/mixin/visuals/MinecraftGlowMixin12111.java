package com.thelads.core.v1_21_11.mixin.visuals;

import com.thelads.core.modules.MobOverlayModule;
import com.thelads.core.v1_21_11.feature.pvp.PvpVisuals12111;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Mob Overlay and shulker bullets on 26.3: the mobs and bullets the module picks get the glowing outline (EntityTeamColorMixin12111 colors it). */
@Mixin(Minecraft.class)
public abstract class MinecraftGlowMixin12111 {
    @Inject(method = "shouldEntityAppearGlowing(Lnet/minecraft/world/entity/Entity;)Z", at = @At("HEAD"), cancellable = true)
    private void ladsMobOverlay(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (MobOverlayModule.active() && MobOverlayModule.outlined(PvpVisuals12111.mobKind(entity))) cir.setReturnValue(true);
    }
}
