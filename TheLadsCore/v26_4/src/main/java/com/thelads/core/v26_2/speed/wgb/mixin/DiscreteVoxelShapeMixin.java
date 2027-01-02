package com.thelads.core.v26_2.speed.wgb.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.wgb.ShapeFaces;
import net.minecraft.world.phys.shapes.DiscreteVoxelShape;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Same faces, same order, see {@link ShapeFaces}. */
@SpeedMixin(feature = "worldgen.region", rivals = {"c2me", "noisium", "noisiumed", "moonrise", "vmp", "lithium"})
@Mixin(DiscreteVoxelShape.class)
public abstract class DiscreteVoxelShapeMixin {
    @Shadow @Final protected int xSize;
    @Shadow @Final protected int ySize;
    @Shadow @Final protected int zSize;

    @WrapMethod(method = "forAllFaces")
    private void lads$speed$wgb$faces(DiscreteVoxelShape.IntFaceConsumer consumer, Operation<Void> original) {
        if ((Object) this instanceof BitSetStorageAccessor bits && ShapeFaces.on()) {
            ShapeFaces.list(bits.lads$speed$wgb$storage(), this.xSize, this.ySize, this.zSize, consumer, to -> original.call(to));
        } else {
            original.call(consumer);
        }
    }
}
