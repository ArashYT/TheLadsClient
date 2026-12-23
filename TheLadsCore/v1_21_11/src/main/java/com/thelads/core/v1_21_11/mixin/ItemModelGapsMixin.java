package com.thelads.core.v1_21_11.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.thelads.core.v1_21_11.feature.SideElements;
import java.util.List;
import net.minecraft.client.renderer.block.model.BlockElement;
import net.minecraft.client.renderer.block.model.ItemModelGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** No see-through seams in generated item models (ItemModelGaps): each edge quad overlaps the faces it meets. */
@Mixin(ItemModelGenerator.class)
public abstract class ItemModelGapsMixin {
    @ModifyReturnValue(method = "createSideElements", at = @At("RETURN"), require = 1)
    private static List<BlockElement> ladsOverlap(List<BlockElement> elements) {
        return SideElements.overlapped(elements);
    }
}
