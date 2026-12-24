package com.thelads.core.v1_21_1.mixin;

import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.resources.model.Material;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.SignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.properties.WoodType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Amendments has the same late-wood-type hole as {@link HangingSignMaterialMixin121} in its own table for the bar that
 * joins a hanging sign to a post. Fill it with the name Amendments would have used.
 */
@Pseudo
@Mixin(targets = "net.mehvahdjukaar.amendments.client.renderers.HangingSignRendererExtension", remap = false)
public abstract class AmendmentsSignExtensionMixin121 {
    // the second Material parameter is the extension bar's
    @ModifyVariable(method = "render", at = @At("HEAD"), argsOnly = true, ordinal = 1, remap = false)
    private static Material lads$lateExtension(Material material, SignBlockEntity tile) {
        if (material != null) {
            return material;
        }
        WoodType type = SignBlock.getWoodType(tile.getBlockState().getBlock());
        String name = type.name().contains(":") ? type.name().replace(":", "/extension_") : "extension_" + type.name();
        return new Material(Sheets.SIGN_SHEET,
                ResourceLocation.fromNamespaceAndPath("amendments", "entity/signs/hanging/" + name));
    }
}
