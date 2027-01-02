package com.thelads.core.v26_2.speed.join.mixin;

import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.join.BiomeTree;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Large builds go to {@link BiomeTree}; it hands the small ones back, and those pass through here untouched. */
@SpeedMixin(feature = "join.biomeTree")
@Mixin(targets = "net.minecraft.world.level.biome.Climate$RTree")
abstract class BiomeTreeBuildMixin {
    @Inject(method = "build", at = @At("HEAD"), cancellable = true)
    private static void lads$speed$join$build(int axes, List<?> nodes, int fanout, CallbackInfoReturnable<Object> cir) {
        if (!SpeedFeature.JOIN_BIOME_TREE.on()) return;
        try {
            if (BiomeTree.fits(axes, nodes.size(), fanout)) {
                cir.setReturnValue(BiomeTree.build(nodes, node -> ((BiomeNodeBoxAccessor) node).lads$speed$join$box()));
            }
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.JOIN_BIOME_TREE, t);
        }
    }
}
