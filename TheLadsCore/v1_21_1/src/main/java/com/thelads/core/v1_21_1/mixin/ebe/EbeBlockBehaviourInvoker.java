package com.thelads.core.v1_21_1.mixin.ebe;

import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** The block's own render shape (protected in 1.21.1), untouched by the baked block entities' change to the state's. */
@Mixin(BlockBehaviour.class)
public interface EbeBlockBehaviourInvoker {
    @Invoker("getRenderShape")
    RenderShape lads$vanillaShape(BlockState state);
}
