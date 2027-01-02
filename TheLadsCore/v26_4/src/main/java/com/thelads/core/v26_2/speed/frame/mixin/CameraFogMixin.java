package com.thelads.core.v26_2.speed.frame.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.frame.ClearAir;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Projection;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/** Method by vancevoj (Antimatter), rebuilt for Lads. See {@link ClearAir}; the first answers are compared with the game's. */
@SpeedMixin(feature = "frame.lessGarbage", rivals = {"immersive_portals", "immersive_portals_core", "imm_ptl", "brokenportals"})
@Mixin(Camera.class)
abstract class CameraFogMixin {
    @Unique private static int lads$speed$frame$compared;

    @Shadow @Final private Minecraft minecraft;
    @Shadow @Final private Projection projection;
    @Shadow private Level level;
    @Shadow private Vec3 position;

    @WrapMethod(method = "calculateFogType()Lnet/minecraft/world/level/material/FogType;")
    private FogType lads$speed$frame$clearAir(Operation<FogType> game) {
        if (!SpeedFeature.FRAME_LESS_GARBAGE.on()) return game.call();
        boolean clear = false;
        try {
            clear = ClearAir.around(level, position, projection, minecraft.options.fov().get());
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.FRAME_LESS_GARBAGE, t);
        }
        if (!clear) return game.call();
        if (lads$speed$frame$compared < 16) {
            lads$speed$frame$compared++;
            FogType own = game.call();
            if (own != FogType.NONE) SpeedFeature.fail(SpeedFeature.FRAME_LESS_GARBAGE, new IllegalStateException("camera in " + own + ", expected air"));
            return own;
        }
        return FogType.NONE;
    }
}
