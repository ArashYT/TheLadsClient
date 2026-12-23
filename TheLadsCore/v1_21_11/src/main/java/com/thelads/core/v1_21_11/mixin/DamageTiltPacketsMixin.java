package com.thelads.core.v1_21_11.mixin;

import com.thelads.core.client.DamageTilt;
import com.thelads.core.modules.HitColorModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket;
import net.minecraft.tags.DamageTypeTags;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Damage tilt: the local player's hurts and their directions, as each packet is applied on the client thread. The server sends a
 * hurt animation (with the hit's yaw) only for hits that knock back; fall, fire and other damage come as a damage event alone.
 */
@Mixin(ClientPacketListener.class)
public class DamageTiltPacketsMixin {
    @Inject(method = "handleDamageEvent", at = @At("TAIL"), require = 1)
    private void lads$recordDamageType(ClientboundDamageEventPacket packet, CallbackInfo callback) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.isSameThread() && mc.level != null) {
            var damageSource = packet.getSource(mc.level);
            if (damageSource != null) {
                var type = HitColorModule.classifyDamageSource(
                    damageSource.getMsgId(),
                    damageSource.is(DamageTypeTags.IS_FIRE),
                    damageSource.is(DamageTypeTags.IS_FALL),
                    damageSource.is(DamageTypeTags.IS_DROWNING)
                );
                HitColorModule.recordDamage(packet.entityId(), type);
            }
        }
    }

    @Inject(method = "handleDamageEvent", at = @At("TAIL"), require = 1)
    private void lads$hurt(ClientboundDamageEventPacket packet, CallbackInfo callback) {
        if (!own(packet.entityId())) return;
        long now = System.currentTimeMillis();
        DamageTilt.CLIENT.hurt(now);
        DamageTilt.CLIENT.direction(Float.NaN, now); // a hit's direction comes in the same batch (handleHurtAnimation) or never: no wait
    }

    @Inject(method = "handleHurtAnimation", at = @At("TAIL"), require = 1)
    private void lads$direction(ClientboundHurtAnimationPacket packet, CallbackInfo callback) {
        if (!own(packet.id())) return;
        long now = System.currentTimeMillis();
        DamageTilt.CLIENT.hurt(now); // the animation starts a hurt itself
        DamageTilt.CLIENT.direction(packet.yaw(), now);
    }

    @Inject(method = "handleSetTime", at = @At("TAIL"), require = 1)
    private void lads$time(net.minecraft.network.protocol.game.ClientboundSetTimePacket packet, CallbackInfo callback) {
        com.thelads.core.client.TpsTracker.get().onTimeUpdate(packet.gameTime());
    }

    private static boolean own(int id) {
        var player = Minecraft.getInstance().player;
        return player != null && player.getId() == id;
    }
}
