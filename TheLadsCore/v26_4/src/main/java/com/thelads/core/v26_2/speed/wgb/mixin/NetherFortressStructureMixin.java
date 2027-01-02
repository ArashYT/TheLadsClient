package com.thelads.core.v26_2.speed.wgb.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thelads.core.v26_2.speed.SpeedMixin;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.level.levelgen.structure.structures.NetherFortressStructure;
import org.spongepowered.asm.mixin.Mixin;

/** Planning one counts its rooms in shared fields: one at a time. */
@SpeedMixin(feature = "worldgen.parallelFeatures", rivals = {"c2me", "noisium", "noisiumed", "moonrise", "vmp", "lithium"})
@Mixin(NetherFortressStructure.class)
public abstract class NetherFortressStructureMixin {
    @WrapMethod(method = "generatePieces")
    private static void lads$speed$wgb$onePlan(StructurePiecesBuilder builder, Structure.GenerationContext context, Operation<Void> original) {
        synchronized (NetherFortressStructure.class) {
            original.call(builder, context);
        }
    }
}
