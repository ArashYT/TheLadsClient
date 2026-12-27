package com.thelads.core.v1_21_1.packcompat.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.model.Material;
import net.minecraft.world.item.ItemStack;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

// Amendments draws an Etched disc in a jukebox from original Etched's DiscAppearanceComponent. Etched
// Refabricated has no such class, so every client that renders that jukebox crashes. Without the class we
// draw the disc here from Etched Refabricated's colours; with original Etched nothing changes.
@Pseudo
@Mixin(targets = "net.mehvahdjukaar.amendments.integration.EtchedCompat", remap = false)
public abstract class AmendmentsEtchedDiscMixin {
    @Unique private static Boolean lads$originalEtched;
    @Unique private static boolean lads$logged;

    @Shadow(remap = false)
    private static void drawColoredQuad(PoseStack pose, VertexConsumer buffer, int lightU, int lightV, int color) {
        throw new AssertionError();
    }

    @Inject(method = "drawDisc", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void lads$drawRefabricatedDisc(ItemStack stack, PoseStack pose, MultiBufferSource buffers,
                                                  int lightU, int lightV, CallbackInfo ci) {
        if (lads$originalEtched == null) {
            try {
                Class.forName("gg.moonflower.etched.common.component.DiscAppearanceComponent", false,
                    ItemStack.class.getClassLoader());
                lads$originalEtched = true;
            } catch (Throwable missing) {
                lads$originalEtched = false;
            }
        }
        if (lads$originalEtched) {
            return;
        }
        ci.cancel();
        try {
            ClassLoader loader = ItemStack.class.getClassLoader();
            Class<?> disc = Class.forName("gg.moonflower.etched.common.item.EtchedMusicDiscItem", false, loader);
            Class<?> client = Class.forName("net.mehvahdjukaar.amendments.AmendmentsClient", false, loader);
            int color = (int) disc.getMethod("getDiscColor", ItemStack.class).invoke(null, stack);
            // Etched's default grey has its own untinted texture, as with original Etched.
            boolean plain = (color & 0xFFFFFF) == 0x515151;
            Material record = (Material) client.getField(plain ? "DEFAULT_RECORD" : "TINTED_RECORD").get(null);
            drawColoredQuad(pose, record.buffer(buffers, RenderType::entityCutout), lightU, lightV, plain ? -1 : color);
            // Pattern 0 is the flat label: top half in the primary colour, bottom half in the secondary.
            Material top = (Material) ((List<?>) client.getField("RECORD_PATTERNS").get(null)).get(0);
            Material bottom = (Material) ((List<?>) client.getField("RECORD_PATTERNS_OVERLAY").get(null)).get(0);
            int primary = (int) disc.getMethod("getLabelPrimaryColor", ItemStack.class).invoke(null, stack);
            int secondary = (int) disc.getMethod("getLabelSecondaryColor", ItemStack.class).invoke(null, stack);
            drawColoredQuad(pose, top.buffer(buffers, RenderType::entityCutout), lightU, lightV, primary);
            drawColoredQuad(pose, bottom.buffer(buffers, RenderType::entityCutout), lightU, lightV, secondary);
            if (!lads$logged) {
                lads$logged = true;
                LoggerFactory.getLogger("TheLadsCore").info("[Lads] drawing Etched Refabricated discs in the Amendments jukebox");
            }
        } catch (Throwable failure) {
            if (!lads$logged) {
                lads$logged = true;
                LoggerFactory.getLogger("TheLadsCore").warn("[Lads] skipped: Etched disc in the Amendments jukebox", failure);
            }
        }
    }
}
