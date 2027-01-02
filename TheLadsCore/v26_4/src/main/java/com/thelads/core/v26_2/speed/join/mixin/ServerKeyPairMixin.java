package com.thelads.core.v26_2.speed.join.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.join.ReadyKeyPair;
import java.security.KeyPair;
import java.security.SecureRandom;
import net.minecraft.util.crypto.SessionKeyExchange;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@SpeedMixin(feature = "join.keyPair")
@Mixin(SessionKeyExchange.ServerSideFactory.class)
abstract class ServerKeyPairMixin {
    @WrapOperation(method = "rekey", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/util/crypto/SessionKeyExchange;createKeyPair(Ljava/security/SecureRandom;)Ljava/security/KeyPair;"))
    private KeyPair lads$speed$join$readyPair(SecureRandom random, Operation<KeyPair> original) {
        KeyPair ready = SpeedFeature.JOIN_KEY_PAIR.on() ? ReadyKeyPair.take() : null;
        return ready != null ? ready : original.call(random);
    }
}
