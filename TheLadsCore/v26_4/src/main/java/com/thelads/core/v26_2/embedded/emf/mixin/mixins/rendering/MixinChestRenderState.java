package com.thelads.core.v26_2.embedded.emf.mixin.mixins.rendering;

import net.minecraft.client.renderer.blockentity.state.ChestRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import com.thelads.core.v26_2.embedded.emf.utils.IEMFCopperChestState;

@Mixin(ChestRenderState.class)
public class MixinChestRenderState implements IEMFCopperChestState {

    @Unique
    private boolean emf$isCopperChest = false;

    @Override
    public boolean emf$isCopperChest() {
        return emf$isCopperChest;
    }

    @Override
    public void emf$setCopperChest(final boolean isCopper) {
        emf$isCopperChest = isCopper;
    }
}
