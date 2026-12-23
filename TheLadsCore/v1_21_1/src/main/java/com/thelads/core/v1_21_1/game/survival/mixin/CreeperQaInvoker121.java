package com.thelads.core.v1_21_1.game.survival.mixin;

import net.minecraft.world.entity.monster.Creeper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** QA only (ParityProbe121): blows a creeper up without waiting for its fuse. */
@Mixin(Creeper.class)
public interface CreeperQaInvoker121 {
    @Invoker("explodeCreeper")
    void lads$explodeCreeper();
}
