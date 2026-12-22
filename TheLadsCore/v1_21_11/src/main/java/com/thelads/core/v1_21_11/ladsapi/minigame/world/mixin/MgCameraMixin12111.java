package com.thelads.core.v1_21_11.ladsapi.minigame.world.mixin;

import com.thelads.core.client.ladsapi.minigame.CameraState;
import com.thelads.core.client.ladsapi.minigame.Minigame;
import com.thelads.core.v1_21_11.ladsapi.minigame.world.CameraRender12111;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Minigame camera shots: after vanilla placed the camera on its entity, a running shot moves the view (position, rotation) and
 * marks it detached so the player's own model draws. Frustum and projection are built after setup, so culling follows the shot.
 */
@Mixin(Camera.class)
public abstract class MgCameraMixin12111 {
    @Shadow private boolean detached;

    @Shadow protected abstract void setPosition(double x, double y, double z);

    @Shadow protected abstract void setRotation(float yRot, float xRot);

    @WrapOperation(method = "update(Lnet/minecraft/client/DeltaTracker;)V", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/Camera;alignWithEntity(F)V"))
    private void lads$shot(Camera self, float partial, Operation<Void> original) {
        original.call(self, partial);
        CameraState.Pose p = CameraRender12111.evaluate(self, Minigame.now());
        if (p == null) {
            net.minecraft.client.player.LocalPlayer me = net.minecraft.client.Minecraft.getInstance().player;
            double[] lock = me == null ? null : com.thelads.core.client.ladsapi.GuiViewLock.pose(me.getYRot(), me.getXRot(), System.currentTimeMillis());
            if (lock != null) setRotation((float) lock[0], (float) lock[1]); // a server GUI page: the view stands still, the mouse only moves the cursor
            return;
        }
        setPosition(p.x(), p.y(), p.z());
        setRotation((float) p.yaw(), (float) p.pitch());
        detached = true;
    }
}
