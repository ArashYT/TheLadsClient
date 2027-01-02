package com.thelads.core.v26_2.speed.enta.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.enta.CubeShape;
import com.thelads.core.v26_2.speed.enta.CubeWriter;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Boxes with a compile of their own (the entity model features' custom ones) never get here. */
@SpeedMixin(feature = "render.modelFast", rivals = {"sodium", "embeddium", "iris", "vulkanmod", "acceleratedrendering", "physicsmod"})
@Mixin(ModelPart.Cube.class)
public abstract class CubeMixin {
    @Unique
    private CubeShape lads$speed$enta$shape;

    @Inject(
        method = "compile(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V",
        at = @At("HEAD"),
        cancellable = true
    )
    private void lads$speed$enta$compile(PoseStack.Pose pose, VertexConsumer out, int light, int overlay, int color, CallbackInfo ci) {
        if (!CubeWriter.ready()) return;
        ModelPart.Cube self = (ModelPart.Cube) (Object) this;
        CubeShape shape = this.lads$speed$enta$shape;
        if (shape == null || !shape.isOf(self.polygons)) {
            shape = CubeWriter.shape(self.polygons);
            if (shape == null) return;
            this.lads$speed$enta$shape = shape;
        }
        if (CubeWriter.write(self, shape, pose, out, light, overlay, color)) ci.cancel();
    }
}
