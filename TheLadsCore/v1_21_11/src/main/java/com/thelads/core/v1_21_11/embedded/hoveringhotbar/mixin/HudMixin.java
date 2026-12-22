// Adapted from Hovering Hotbar 26.3.0 by Fuzs (MPL-2.0); modified by The Lads: repackaged into Lads Core, applied before
// Core's SmoothHotbar redirect of the same call so the taller selection reaches it.
package com.thelads.core.v1_21_11.embedded.hoveringhotbar.mixin;

import net.minecraft.client.gui.Gui;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Slice;

@Mixin(value = Gui.class, priority = 900)
abstract class HudMixin {

    @ModifyArg(method = "extractItemHotbar",
               at = @At(value = "INVOKE",
                        target = "Lnet/minecraft/client/gui/GuiGraphics;blitSprite(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIII)V"),
               index = 5,
               slice = @Slice(from = @At(value = "FIELD",
                                         target = "Lnet/minecraft/client/gui/Gui;HOTBAR_SELECTION_SPRITE:Lnet/minecraft/resources/Identifier;",
                                         opcode = Opcodes.GETSTATIC),
                              to = @At(value = "FIELD",
                                       target = "Lnet/minecraft/client/gui/Gui;HOTBAR_OFFHAND_LEFT_SPRITE:Lnet/minecraft/resources/Identifier;",
                                       opcode = Opcodes.GETSTATIC)))
    private int extractItemHotbar(int height) {
        return height == 23 ? 24 : height;
    }
}
