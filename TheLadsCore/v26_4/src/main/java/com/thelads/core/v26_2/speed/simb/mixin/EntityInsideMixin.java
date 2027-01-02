package com.thelads.core.v26_2.speed.simb.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.simb.InsideScan;
import com.thelads.core.v26_2.speed.simb.WallScan;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import org.spongepowered.asm.mixin.Mixin;

/** See {@link InsideScan} and {@link WallScan}. */
@SpeedMixin(feature = "sim.sectionMask", rivals = {"lithium", "moonrise"})
@Mixin(Entity.class)
public abstract class EntityInsideMixin {
    @WrapMethod(method = "checkInsideBlocks(Ljava/util/List;Lnet/minecraft/world/entity/InsideBlockEffectApplier$StepBasedCollector;)V")
    private void lads$speed$simb$skipQuiet(List<?> movements, InsideBlockEffectApplier.StepBasedCollector effects, Operation<Void> original) {
        if (SpeedFeature.SIM_SECTION_MASK.on()) {
            try {
                if (InsideScan.nothingReacts((Entity) (Object) this, movements)) return;
            } catch (Throwable t) {
                SpeedFeature.fail(SpeedFeature.SIM_SECTION_MASK, t);
            }
        }
        original.call(movements, effects);
    }

    @WrapMethod(method = "isInWall()Z")
    private boolean lads$speed$simb$plainLoop(Operation<Boolean> original) {
        if (!SpeedFeature.SIM_SECTION_MASK.on()) return original.call();
        boolean inWall;
        try {
            inWall = WallScan.inWall((Entity) (Object) this);
        } catch (Throwable t) {
            SpeedFeature.fail(SpeedFeature.SIM_SECTION_MASK, t);
            return original.call();
        }
        if (WallScan.CHECK.next()) {
            boolean vanilla = original.call();
            if (vanilla != inWall) SpeedFeature.fail(SpeedFeature.SIM_SECTION_MASK, new IllegalStateException("head-in-block answer differs"));
            return vanilla;
        }
        return inWall;
    }
}
