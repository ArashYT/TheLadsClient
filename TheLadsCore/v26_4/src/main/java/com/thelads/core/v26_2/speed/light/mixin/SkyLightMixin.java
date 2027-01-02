package com.thelads.core.v26_2.speed.light.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.light.LightRun;
import net.minecraft.world.level.lighting.SkyLightEngine;
import net.minecraft.world.level.lighting.LightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Sky light through {@link LightRun}; the game's method still runs after it, to publish. */
@SpeedMixin(feature = "light.engineSky", rivals = {"scalablelux", "starlight", "moonrise", "phosphor"})
@Mixin(LightEngine.class)
public abstract class SkyLightMixin {
    @Unique private LightRun lads$speed$light$sky;

    @WrapMethod(method = "runLightUpdates")
    private int lads$speed$light$runSky(Operation<Integer> original) {
        if (!SpeedFeature.LIGHT_ENGINE_SKY.on() || !((Object) this instanceof SkyLightEngine engine)) return original.call();
        if (lads$speed$light$sky == null) {
            lads$speed$light$sky = LightRun.of(engine);
            if (lads$speed$light$sky == null) return original.call();
        }
        return lads$speed$light$sky.run(() -> original.call());
    }
}
