package com.thelads.core.v26_2.speed.memb.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.memb.BakedCube;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDefinition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * A finished box is not changed after it is made (only its part moves), so every renderer baking the same definition
 * can hold the same one. The embedded Entity Model Features only rewrites boxes of its own subclass, which never come
 * from a definition, and what it notes on a vanilla box depends on the definition and texture size alone.
 */
@SpeedMixin(feature = "mem.entityModels", rivals = {"entity_model_features", "physicsmod"})
@Mixin(CubeDefinition.class)
public abstract class CubeDefinitionMixin {
    @Unique private BakedCube lads$speed$memb$baked;

    @WrapMethod(method = "bake")
    private ModelPart.Cube lads$speed$memb$bakeOnce(int textureWidth, int textureHeight, Operation<ModelPart.Cube> original) {
        if (!SpeedFeature.MEM_ENTITY_MODELS.on()) return original.call(textureWidth, textureHeight);
        BakedCube baked = lads$speed$memb$baked; // a record: safe to see from another thread, worst case baked twice
        if (baked == null || baked.textureWidth() != textureWidth || baked.textureHeight() != textureHeight) {
            baked = new BakedCube(textureWidth, textureHeight, original.call(textureWidth, textureHeight));
            lads$speed$memb$baked = baked;
        }
        return baked.cube();
    }
}
