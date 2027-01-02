package com.thelads.core.v26_2.speed.frame.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.frame.WeatherColumns;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.client.renderer.state.level.WeatherRenderState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;

/** Method by vancevoj (Antimatter), rebuilt for Lads. See {@link WeatherColumns}. */
@SpeedMixin(feature = "render.weatherCache", rivals = {"vmp", "particlerain", "immersive_portals", "immersive_portals_core", "imm_ptl", "brokenportals"})
@Mixin(WeatherEffectRenderer.class)
abstract class WeatherColumnsMixin {
    @WrapMethod(method = "extractRenderState(Lnet/minecraft/client/multiplayer/ClientLevel;FLnet/minecraft/world/phys/Vec3;Lnet/minecraft/client/renderer/state/level/WeatherRenderState;)V")
    private void lads$speed$frame$columns(ClientLevel level, float partial, Vec3 camera, WeatherRenderState state, Operation<Void> game) {
        if (!SpeedFeature.RENDER_WEATHER_CACHE.on()) {
            game.call(level, partial, camera, state);
        } else if (WeatherColumns.gameFirst()) {
            game.call(level, partial, camera, state);
            WeatherColumns.compare(level, partial, camera, state);
        } else if (!WeatherColumns.fill(level, partial, camera, state)) {
            game.call(level, partial, camera, state);
        }
    }
}
