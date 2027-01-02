package com.thelads.core.v26_2.speed.join.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.UnboundedMapCodec;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.join.HashedMapCodec;
import java.util.function.Function;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A player's advancement file goes through {@link HashedMapCodec}, which asks the switch at every read. */
@SpeedMixin(feature = "join.advancements")
@Mixin(targets = "net.minecraft.server.PlayerAdvancements$Data")
abstract class AdvancementFileMixin {
    @SuppressWarnings({"unchecked", "rawtypes"})
    @WrapOperation(method = "<clinit>", at = @At(value = "INVOKE",
            target = "Lcom/mojang/serialization/codecs/UnboundedMapCodec;xmap(Ljava/util/function/Function;Ljava/util/function/Function;)Lcom/mojang/serialization/Codec;"))
    private static Codec lads$speed$join$hashedMap(UnboundedMapCodec library, Function to, Function from, Operation<Codec> original) {
        return new HashedMapCodec(library, SpeedFeature.JOIN_ADVANCEMENTS::on, t -> SpeedFeature.fail(SpeedFeature.JOIN_ADVANCEMENTS, (Throwable) t)).xmap(to, from);
    }
}
