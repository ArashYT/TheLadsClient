package com.thelads.core.v1_21_11.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.thelads.core.v1_21_11.feature.SideElements;
import java.util.List;
import net.minecraft.client.renderer.block.model.BlockElement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Sodium builds the edge elements of generated item models itself: the same overlap as ItemModelGapsMixin. */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.immediate.model.ImprovedItemModelBuilder", remap = false)
public abstract class SodiumItemModelGapsMixin {
    @ModifyReturnValue(method = "bakeSideQuads", at = @At("RETURN"), require = 0)
    private static List<BlockElement> ladsOverlap(List<BlockElement> elements) {
        return SideElements.overlapped(elements);
    }
}
