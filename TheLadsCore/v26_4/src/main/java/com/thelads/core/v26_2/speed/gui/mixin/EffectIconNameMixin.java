package com.thelads.core.v26_2.speed.gui.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.gui.KeptPieces;
import java.util.Optional;
import java.util.function.Function;
import net.minecraft.client.gui.Hud;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The icon name of an effect ("mob_effect/" before its id) is put together once, not for every icon of every frame. */
@SpeedMixin(feature = "gui.spriteBatch", rivals = {"immediatelyfast", "exordium"})
@Mixin(Hud.class)
abstract class EffectIconNameMixin {
    /** The second map of the chain: effect id to icon name. */
    @WrapOperation(method = "getMobEffectSprite",
        at = @At(value = "INVOKE", target = "Ljava/util/Optional;map(Ljava/util/function/Function;)Ljava/util/Optional;", ordinal = 1))
    private static Optional<Identifier> lads$speed$gui$iconName(
        Optional<Identifier> id, Function<Identifier, Identifier> naming, Operation<Optional<Identifier>> original
    ) {
        if (id.isEmpty() || !SpeedFeature.GUI_SPRITE_BATCH.on()) return original.call(id, naming);
        return KeptPieces.effectIcon(id.get(), effect -> original.call(id, naming));
    }
}
