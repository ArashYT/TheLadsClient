package com.thelads.core.v1_21_1.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.resources.model.Material;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.properties.WoodType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The hanging sign material table is filled once, when {@link Sheets} loads. A wood type registered later (Twilight
 * Forest does it in its client init) has no entry and its sign crashes the renderer: build the vanilla material then.
 */
@Mixin(Sheets.class)
public abstract class HangingSignMaterialMixin121 {
    @Unique
    private static final Map<WoodType, Material> LADS_LATE = new HashMap<>();

    @ModifyReturnValue(method = "getHangingSignMaterial", at = @At("RETURN"))
    private static Material lads$lateWoodType(Material material, WoodType type) {
        if (material != null) {
            return material;
        }
        return LADS_LATE.computeIfAbsent(type, t -> new Material(Sheets.SIGN_SHEET,
                ResourceLocation.parse(t.name()).withPrefix("entity/signs/hanging/")));
    }
}
