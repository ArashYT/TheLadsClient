package com.thelads.core.v26_2.speed.boot.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.font.GlyphProvider;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.boot.FontPrep;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.List;
import java.util.Set;
import net.minecraft.client.gui.font.FontOption;
import net.minecraft.client.gui.font.FontSet;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Takes the selection {@link FontPrep} has made, or lets the game make it. */
@SpeedMixin(feature = "boot.fontPrep")
@Mixin(FontSet.class)
abstract class FontSetPrepMixin {
    @Shadow @Final private Int2ObjectMap<IntList> glyphsByWidth;

    @WrapMethod(method = "selectProviders")
    private List<GlyphProvider> lads$speed$boot$takeSelection(List<GlyphProvider.Conditional> providers, Set<FontOption> options, Operation<List<GlyphProvider>> own) {
        // the game has just emptied glyphsByWidth; if not, its own code has to add to what is there
        FontPrep.Ready ready = glyphsByWidth.isEmpty() ? FontPrep.take(providers, options) : null;
        if (ready == null) return own.call(providers, options);
        if (FontPrep.check(ready)) {
            List<GlyphProvider> vanilla = own.call(providers, options);
            if (!vanilla.equals(ready.providers()) || !glyphsByWidth.equals(ready.byWidth())) {
                SpeedFeature.fail(SpeedFeature.BOOT_FONT_PREP, new IllegalStateException("font selection differs from the game's"));
            }
            return vanilla;
        }
        glyphsByWidth.putAll(ready.byWidth());
        return ready.providers();
    }
}
