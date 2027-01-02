package com.thelads.core.v26_2.speed.light.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.light.LightRun;
import net.minecraft.world.level.lighting.BlockLightEngine;
import net.minecraft.world.level.lighting.LightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Block light through {@link LightRun}; the game's method still runs after it, to publish. */
@SpeedMixin(feature = "light.engineBlock", rivals = {"scalablelux", "starlight", "moonrise", "phosphor"})
@Mixin(LightEngine.class)
public abstract class BlockLightMixin {
    @Unique private LightRun lads$speed$light$block;

    @WrapMethod(method = "runLightUpdates")
    private int lads$speed$light$runBlock(Operation<Integer> original) {
        if (!SpeedFeature.LIGHT_ENGINE_BLOCK.on() || !((Object) this instanceof BlockLightEngine engine)) return original.call();
        if (lads$speed$light$block == null) {
            lads$speed$light$block = LightRun.of(engine);
            if (lads$speed$light$block == null) return original.call();
        }
        return lads$speed$light$block.run(() -> original.call());
    }
}
